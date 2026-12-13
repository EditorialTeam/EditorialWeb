package com.editorial.ai.service.training;

import ai.djl.MalformedModelException;
import ai.djl.Model;
import ai.djl.engine.Engine;
import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.Parameter;
import ai.djl.training.DefaultTrainingConfig;
import ai.djl.training.GradientCollector;
import ai.djl.training.Trainer;
import ai.djl.training.dataset.Batch;
import ai.djl.training.initializer.Initializer;
import ai.djl.training.initializer.XavierInitializer;
import ai.djl.training.optimizer.Adam;
import ai.djl.training.optimizer.Optimizer;
import ai.djl.training.tracker.Tracker;
import ai.djl.translate.TranslateException;
import com.editorial.ai.configuration.TrainingConfig;
import com.editorial.ai.model.entity.DatasetSample;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class ArticleTrainingService {

    public static final String ARCHITECTURE_SUMMARY =
            "embedding=128, 2xBiLSTM(hidden=128, bidirectional=true, dropout=0.3), "
                    + "padding-aware pooling(h_last+mean+max=768 -> 256), "
                    + "concat(8 meta)=264 -> shared(128) -> heads(approval=1, engagement=3)";

    private final TextPreprocessor textPreprocessor;
    private final ArticleFeatureExtractor featureExtractor;
    private final TrainingEvaluator trainingEvaluator;
    private final ObjectMapper objectMapper;

    public TrainingReport trainFromFiles(TrainingConfig config) {
        Path artifactsDir = Path.of(config.getArtifactsDir());
        Path processedDir = Path.of(config.getProcessedDir());

        Vocabulary vocabulary = Vocabulary.load(artifactsDir.resolve("vocab.json"), objectMapper);
        PreprocessingConfig preprocessingConfig =
                PreprocessingConfig.load(artifactsDir.resolve("config.json"), objectMapper);

        List<DatasetSample> trainSamples = readJsonl(processedDir.resolve("train.jsonl"));
        List<DatasetSample> valSamples = readJsonl(processedDir.resolve("val.jsonl"));
        Path testPath = processedDir.resolve("test.jsonl");
        List<DatasetSample> testSamples = Files.exists(testPath) ? readJsonl(testPath) : List.of();

        return train(trainSamples, valSamples, testSamples, vocabulary, preprocessingConfig, config);
    }

    public TrainingReport train(
            List<DatasetSample> trainSamples,
            List<DatasetSample> valSamples,
            List<DatasetSample> testSamples,
            Vocabulary vocabulary,
            PreprocessingConfig preprocessingConfig,
            TrainingConfig config
    ) {
        if (trainSamples == null || trainSamples.isEmpty()) {
            throw new IllegalArgumentException("trainSamples must not be empty");
        }
        if (valSamples == null || valSamples.isEmpty()) {
            throw new IllegalArgumentException("valSamples must not be empty");
        }

        Engine.getInstance().setRandomSeed((int) config.getSeed());

        MaskedMultiTaskLoss loss = new MaskedMultiTaskLoss(
                config.getApprovalLossWeight(),
                config.getEngagementLossWeight()
        );

        Adam.Builder adamBuilder = Adam.builder()
                .optLearningRateTracker(Tracker.fixed(config.getLearningRate()));
        if (config.getGradClipNorm() > 0f) {
            adamBuilder.optClipGrad(config.getGradClipNorm());
        }
        Optimizer optimizer = adamBuilder.build();

        DefaultTrainingConfig djlConfig = new DefaultTrainingConfig(loss)
                .optOptimizer(optimizer)
                .optInitializer(new XavierInitializer(), Parameter.Type.WEIGHT)
                .optInitializer(Initializer.ZEROS, Parameter.Type.BIAS);

        Path modelDir = Path.of(config.getModelDir());
        int seqLen = vocabulary.getMaxLen();
        int metaDim = preprocessingConfig.getFeatureOrder().size();

        List<TrainingReport.EpochLog> epochLogs = new ArrayList<>();
        double bestValLoss = Double.POSITIVE_INFINITY;
        int bestEpoch = 0;
        int epochsWithoutImprovement = 0;
        boolean earlyStopped = false;

        try {
            Files.createDirectories(modelDir);

            try (Model model = Model.newInstance(config.getModelName())) {
                model.setBlock(new MultiTaskArticleBlock(vocabulary.size()));

                try (Trainer trainer = model.newTrainer(djlConfig)) {
                    trainer.initialize(
                            new Shape(config.getBatchSize(), seqLen),
                            new Shape(config.getBatchSize(), seqLen),
                            new Shape(config.getBatchSize(), metaDim)
                    );

                    EditorialDataset trainDataset = buildDataset(
                            trainSamples, vocabulary, preprocessingConfig, config.getBatchSize(), true);
                    trainDataset.prepare();

                    log.info("Starting training: train={}, val={}, test={}, vocabSize={}, batchSize={}, lr={}, seed={}",
                            trainSamples.size(), valSamples.size(),
                            testSamples != null ? testSamples.size() : 0,
                            vocabulary.size(), config.getBatchSize(), config.getLearningRate(), config.getSeed());

                    for (int epoch = 1; epoch <= config.getMaxEpochs(); epoch++) {
                        double trainLossWeightedSum = 0.0;
                        int trainCount = 0;

                        for (Batch batch : trainer.iterateDataset(trainDataset)) {
                            try (batch) {
                                try (GradientCollector gc = trainer.newGradientCollector()) {
                                    NDList predictions = trainer.forward(batch.getData());
                                    NDArray lossValue = loss.evaluate(batch.getLabels(), predictions);
                                    float scalarLoss = lossValue.getFloat();
                                    if (Float.isNaN(scalarLoss) || Float.isInfinite(scalarLoss)) {
                                        throw new IllegalStateException(
                                                "Non-finite training loss at epoch " + epoch + ": " + scalarLoss);
                                    }
                                    gc.backward(lossValue);

                                    int batchSize = batch.getSize();
                                    trainLossWeightedSum += scalarLoss * batchSize;
                                    trainCount += batchSize;
                                }
                                trainer.step();
                            }
                        }

                        double trainBatchMeanLoss = trainCount > 0 ? trainLossWeightedSum / trainCount : 0.0;

                        EvaluationReport valReport = trainingEvaluator.evaluate(
                                model.getBlock(),
                                model.getNDManager(),
                                valSamples,
                                group -> buildDataset(group, vocabulary, preprocessingConfig, config.getBatchSize(), false),
                                loss
                        );

                        epochLogs.add(new TrainingReport.EpochLog(epoch, trainBatchMeanLoss, valReport));

                        double valSelectionLoss = extractValidationSelectionLoss(valReport);
                        log.info("Epoch {}/{} -> trainLoss={}, valRealPublic=[{}], valSynthetic=[{}]",
                                epoch, config.getMaxEpochs(),
                                fmt(trainBatchMeanLoss),
                                formatGroup(valReport.realAndPublic()),
                                formatGroup(valReport.synthetic()));

                        if (valSelectionLoss < bestValLoss) {
                            bestValLoss = valSelectionLoss;
                            bestEpoch = epoch;
                            epochsWithoutImprovement = 0;

                            model.setProperty("Epoch", String.valueOf(epoch));
                            model.setProperty("BestValLoss", String.format(Locale.US, "%.6f", bestValLoss));
                            model.setProperty("Architecture", ARCHITECTURE_SUMMARY);
                            model.setProperty("GruReplacementAllowed", String.valueOf(config.isGruReplacementAllowed()));
                            model.save(modelDir, config.getModelName());
                            log.info("Saved best checkpoint at epoch {} (valLoss={})", epoch, fmt(bestValLoss));
                        } else {
                            epochsWithoutImprovement++;
                            if (epochsWithoutImprovement >= config.getEarlyStoppingPatience()) {
                                earlyStopped = true;
                                log.info("Early stopping triggered at epoch {} (patience={})",
                                        epoch, config.getEarlyStoppingPatience());
                                break;
                            }
                        }
                    }
                }
            }

            // Перезагружаем лучший checkpoint и считаем финальные раздельные метрики
            EvaluationReport bestTrainReport;
            EvaluationReport bestValReport;
            EvaluationReport bestTestReport = null;

            try (Model bestModel = Model.newInstance(config.getModelName())) {
                bestModel.setBlock(new MultiTaskArticleBlock(vocabulary.size()));
                bestModel.load(modelDir, config.getModelName());

                bestTrainReport = trainingEvaluator.evaluate(
                        bestModel.getBlock(),
                        bestModel.getNDManager(),
                        trainSamples,
                        group -> buildDataset(group, vocabulary, preprocessingConfig, config.getBatchSize(), false),
                        loss
                );
                bestValReport = trainingEvaluator.evaluate(
                        bestModel.getBlock(),
                        bestModel.getNDManager(),
                        valSamples,
                        group -> buildDataset(group, vocabulary, preprocessingConfig, config.getBatchSize(), false),
                        loss
                );
                if (testSamples != null && !testSamples.isEmpty()) {
                    bestTestReport = trainingEvaluator.evaluate(
                            bestModel.getBlock(),
                            bestModel.getNDManager(),
                            testSamples,
                            group -> buildDataset(group, vocabulary, preprocessingConfig, config.getBatchSize(), false),
                            loss
                    );
                }
            }

            TrainingReport report = new TrainingReport(
                    Instant.now().toString(),
                    ARCHITECTURE_SUMMARY,
                    config.isGruReplacementAllowed(),
                    vocabulary.size(),
                    seqLen,
                    metaDim,
                    new TrainingReport.Hyperparameters(
                            config.getSeed(),
                            config.getBatchSize(),
                            config.getLearningRate(),
                            config.getMaxEpochs(),
                            config.getEarlyStoppingPatience(),
                            config.getApprovalLossWeight(),
                            config.getEngagementLossWeight(),
                            config.getGradClipNorm()
                    ),
                    bestEpoch,
                    bestValLoss,
                    earlyStopped,
                    modelDir.toString(),
                    config.getModelName(),
                    epochLogs,
                    bestTrainReport,
                    bestValReport,
                    bestTestReport,
                    "Checkpoint selected strictly on validation set; test evaluated once for final reporting. "
                            + "Real/public and synthetic metrics are separated; missing approval targets yield null approval metrics."
            );

            Path reportPath = modelDir.resolve("training_report.json");
            String reportJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(report);
            Files.writeString(reportPath, reportJson, StandardCharsets.UTF_8);

            log.info("Training finished. Best epoch={}, bestValLoss={}, report saved to {}",
                    bestEpoch, fmt(bestValLoss), reportPath);
            return report;

        } catch (IOException e) {
            throw new UncheckedIOException("I/O error during training", e);
        } catch (TranslateException | MalformedModelException e) {
            throw new IllegalStateException("DJL error during training", e);
        }
    }

    private EditorialDataset buildDataset(
            List<DatasetSample> samples,
            Vocabulary vocabulary,
            PreprocessingConfig preprocessingConfig,
            int batchSize,
            boolean shuffle
    ) {
        return EditorialDataset.builder()
                .samples(samples)
                .textPreprocessor(textPreprocessor)
                .vocabulary(vocabulary)
                .featureExtractor(featureExtractor)
                .preprocessingConfig(preprocessingConfig)
                .setSampling(batchSize, shuffle)
                .build();
    }

    private List<DatasetSample> readJsonl(Path path) {
        List<DatasetSample> samples = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    samples.add(objectMapper.readValue(trimmed, DatasetSample.class));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read JSONL from " + path, e);
        }
        return samples;
    }

    private static double extractValidationSelectionLoss(EvaluationReport valReport) {
        if (valReport.realAndPublic() != null && valReport.realAndPublic().meanLoss() != null) {
            return valReport.realAndPublic().meanLoss();
        }
        if (valReport.synthetic() != null && valReport.synthetic().meanLoss() != null) {
            return valReport.synthetic().meanLoss();
        }
        throw new IllegalStateException("Validation report has no evaluated samples");
    }

    private static String formatGroup(EvaluationReport.GroupMetrics g) {
        if (g == null) {
            return "none";
        }
        return String.format(
                Locale.US,
                "n=%d, loss=%s, appAcc=%s, appF1=%s, engAcc=%s, engMacroF1=%s",
                g.sampleCount(),
                fmt(g.meanLoss()),
                fmt(g.approvalAccuracy()),
                fmt(g.approvalF1()),
                fmt(g.engagementAccuracy()),
                fmt(g.engagementMacroF1())
        );
    }

    private static String fmt(Double value) {
        return value == null ? "N/A" : String.format(Locale.US, "%.4f", value);
    }
}