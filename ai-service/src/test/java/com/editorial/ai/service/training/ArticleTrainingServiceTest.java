package com.editorial.ai.service.training;

import ai.djl.Model;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.training.ParameterStore;
import ai.djl.training.dataset.Batch;
import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.configuration.TrainingConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticleTrainingServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void trainsOnMiniDatasetSavesCheckpointAndReloadsForInference() throws Exception {
        ObjectMapper objectMapper = JsonMapper.builder().build();
        TextPreprocessor preprocessor = new TextPreprocessor();
        ArticleFeatureExtractor featureExtractor = new ArticleFeatureExtractor(preprocessor);
        TrainingEvaluator evaluator = new TrainingEvaluator();
        ArticleTrainingService trainingService = new ArticleTrainingService(
                preprocessor, featureExtractor, evaluator, objectMapper);

        List<DatasetSample> trainSamples = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            trainSamples.add(publicSample("pub-tr-" + i, i % 3));
            trainSamples.add(syntheticSample("syn-tr-" + i, i % 2, i % 3));
        }
        List<DatasetSample> valSamples = List.of(
                publicSample("pub-val-0", 0),
                publicSample("pub-val-1", 1),
                publicSample("pub-val-2", 2)
        );
        List<DatasetSample> testSamples = List.of(
                publicSample("pub-test-0", 0),
                publicSample("pub-test-1", 2)
        );

        Vocabulary vocabulary = Vocabulary.build(trainSamples, preprocessor, 1, 500);
        PipelineConfig pipelineConfig = new PipelineConfig();
        pipelineConfig.getAuthorHistory().setDefaultNewAuthorApprovalRate(0.5);
        PreprocessingConfig preprocessingConfig = featureExtractor.fitConfig(trainSamples, pipelineConfig);

        Path modelDir = tempDir.resolve("model");
        TrainingConfig config = new TrainingConfig();
        config.setSeed(42L);
        config.setBatchSize(4);
        config.setLearningRate(0.005f);
        config.setMaxEpochs(3);
        config.setEarlyStoppingPatience(3);
        config.setApprovalLossWeight(1.0f);
        config.setEngagementLossWeight(1.0f);
        config.setGradClipNorm(5.0f);
        config.setModelDir(modelDir.toString());
        config.setModelName("editorial-test");
        config.setGruReplacementAllowed(true);

        TrainingReport report = trainingService.train(
                trainSamples, valSamples, testSamples, vocabulary, preprocessingConfig, config);

        assertEquals(3, report.epochs().size());
        assertTrue(report.bestEpoch() >= 1 && report.bestEpoch() <= 3);
        assertFalse(Double.isNaN(report.bestValidationLoss()) || Double.isInfinite(report.bestValidationLoss()));

        for (TrainingReport.EpochLog epochLog : report.epochs()) {
            assertFalse(Double.isNaN(epochLog.trainBatchMeanLoss()));
            assertFalse(Double.isInfinite(epochLog.trainBatchMeanLoss()));
        }

        // Разделение real/public и synthetic
        assertNotNull(report.bestCheckpointTrain().realAndPublic());
        assertNotNull(report.bestCheckpointTrain().synthetic());
        assertNotNull(report.bestCheckpointValidation().realAndPublic());
        assertNull(report.bestCheckpointValidation().synthetic());
        assertNull(report.bestCheckpointValidation().realAndPublic().approvalAccuracy());
        assertNotNull(report.bestCheckpointTest().realAndPublic());

        // Проверяем наличие report и checkpoint на диске
        Path reportPath = modelDir.resolve("training_report.json");
        assertTrue(Files.exists(reportPath));
        TrainingReport deserialized = objectMapper.readValue(Files.readString(reportPath), TrainingReport.class);
        assertEquals(report.bestEpoch(), deserialized.bestEpoch());

        // Проверяем, что сохранённый checkpoint реально грузится и делает forward
        try (Model loaded = Model.newInstance(config.getModelName())) {
            loaded.setBlock(new MultiTaskArticleBlock(vocabulary.size()));
            loaded.load(modelDir, config.getModelName());

            EditorialDataset testDataset = EditorialDataset.builder()
                    .samples(testSamples)
                    .textPreprocessor(preprocessor)
                    .vocabulary(vocabulary)
                    .featureExtractor(featureExtractor)
                    .preprocessingConfig(preprocessingConfig)
                    .setSampling(2, false)
                    .build();
            testDataset.prepare();

            try (NDManager mgr = loaded.getNDManager().newSubManager()) {
                ParameterStore ps = new ParameterStore(mgr, false);
                for (Batch batch : testDataset.getData(mgr)) {
                    try (batch) {
                        NDList out = loaded.getBlock().forward(ps, batch.getData(), false);
                        assertEquals(2, out.size());
                        assertEquals(2, out.get(0).getShape().get(0));
                        assertEquals(1, out.get(0).getShape().get(1));
                        assertEquals(3, out.get(1).getShape().get(1));
                    }
                }
            }
        }
    }

    private static DatasetSample publicSample(String id, int levelIdx) {
        EngagementLevel level = EngagementLevel.values()[levelIdx];
        String topic = switch (level) {
            case LOW -> "короткая заметка про настройки";
            case MEDIUM -> "подробный разбор архитектуры java spring";
            case HIGH -> "глубокое исследование производительности нейросетей и jvm";
        };
        return DatasetSample.builder()
                .id(id)
                .dataSourceType(DataSourceType.PUBLIC_CORPUS)
                .synthetic(false)
                .title("Статья " + id + " " + topic)
                .content("Контент статьи про " + topic + " с примерами кода и тестами.")
                .hasCover(levelIdx > 0)
                .imagesCount(levelIdx)
                .authorApprovalRate(0.5 + levelIdx * 0.1)
                .newAuthor(levelIdx == 0)
                .approvalLabel(null)
                .hasApprovalTarget(false)
                .engagementLevel(level)
                .hasEngagementTarget(true)
                .build();
    }

    private static DatasetSample syntheticSample(String id, int approval, int levelIdx) {
        EngagementLevel level = EngagementLevel.values()[levelIdx];
        return DatasetSample.builder()
                .id(id)
                .dataSourceType(DataSourceType.SYNTHETIC_DEMO)
                .synthetic(true)
                .title(approval == 1 ? "Качественная инженерная статья" : "Короткий черновик без деталей")
                .content(approval == 1
                        ? "Детальный технический разбор архитектуры сервиса и нагрузочного тестирования."
                        : "Мало текста без примеров.")
                .hasCover(approval == 1)
                .imagesCount(approval == 1 ? 2 : 0)
                .authorApprovalRate(approval == 1 ? 0.9 : 0.2)
                .newAuthor(approval == 0)
                .approvalLabel(approval)
                .hasApprovalTarget(true)
                .engagementLevel(level)
                .hasEngagementTarget(true)
                .build();
    }
}