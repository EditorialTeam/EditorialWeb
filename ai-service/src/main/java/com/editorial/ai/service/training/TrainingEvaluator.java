package com.editorial.ai.service.training;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.nn.Block;
import ai.djl.training.ParameterStore;
import ai.djl.training.dataset.Batch;
import ai.djl.training.dataset.RandomAccessDataset;
import ai.djl.translate.TranslateException;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

@Component
public class TrainingEvaluator {

    private static final int NUM_ENGAGEMENT_CLASSES = 3;

    public EvaluationReport evaluate(
            Block block,
            NDManager manager,
            List<DatasetSample> samples,
            Function<List<DatasetSample>, RandomAccessDataset> datasetFactory,
            MaskedMultiTaskLoss loss
    ) throws IOException, TranslateException {
        Objects.requireNonNull(block, "block must not be null");
        Objects.requireNonNull(manager, "manager must not be null");
        Objects.requireNonNull(samples, "samples must not be null");
        Objects.requireNonNull(datasetFactory, "datasetFactory must not be null");
        Objects.requireNonNull(loss, "loss must not be null");

        List<DatasetSample> realAndPublicSamples = new ArrayList<>();
        List<DatasetSample> syntheticSamples = new ArrayList<>();

        for (DatasetSample sample : samples) {
            if (isSynthetic(sample)) {
                syntheticSamples.add(sample);
            } else {
                realAndPublicSamples.add(sample);
            }
        }

        EvaluationReport.GroupMetrics realAndPublicMetrics = realAndPublicSamples.isEmpty()
                ? null
                : evaluateGroup(block, manager, datasetFactory.apply(realAndPublicSamples), loss);

        EvaluationReport.GroupMetrics syntheticMetrics = syntheticSamples.isEmpty()
                ? null
                : evaluateGroup(block, manager, datasetFactory.apply(syntheticSamples), loss);

        return new EvaluationReport(realAndPublicMetrics, syntheticMetrics);
    }

    public EvaluationReport.GroupMetrics evaluateGroup(
            Block block,
            NDManager parentManager,
            RandomAccessDataset dataset,
            MaskedMultiTaskLoss loss
    ) throws IOException, TranslateException {
        dataset.prepare();

        int sampleCount = 0;
        double weightedLossSum = 0.0;

        int appTp = 0;
        int appFp = 0;
        int appFn = 0;
        int appTn = 0;

        int engagementCount = 0;
        int[][] confusion = new int[NUM_ENGAGEMENT_CLASSES][NUM_ENGAGEMENT_CLASSES];

        try (NDManager subManager = parentManager.newSubManager()) {
            ParameterStore parameterStore = new ParameterStore(subManager, false);

            for (Batch batch : dataset.getData(subManager)) {
                try (batch) {
                    NDList predictions = block.forward(parameterStore, batch.getData(), false);
                    NDArray batchLoss = loss.evaluate(batch.getLabels(), predictions);

                    int batchSize = batch.getSize();
                    sampleCount += batchSize;
                    weightedLossSum += batchLoss.getFloat() * batchSize;

                    float[] appLogits = predictions.get(0).reshape(-1).toFloatArray();
                    float[] appLabels = batch.getLabels().get(0).reshape(-1).toFloatArray();
                    float[] appMasks = batch.getLabels().get(1).reshape(-1).toFloatArray();

                    float[] engLogits = predictions.get(1).reshape(-1).toFloatArray();
                    long[] engLabels = batch.getLabels().get(2).reshape(-1).toLongArray();
                    float[] engMasks = batch.getLabels().get(3).reshape(-1).toFloatArray();

                    for (int i = 0; i < batchSize; i++) {
                        if (appMasks[i] > 0.5f) {
                            int pred = sigmoid(appLogits[i]) >= 0.5 ? 1 : 0;
                            int actual = appLabels[i] >= 0.5f ? 1 : 0;
                            if (pred == 1 && actual == 1) {
                                appTp++;
                            } else if (pred == 1) {
                                appFp++;
                            } else if (actual == 1) {
                                appFn++;
                            } else {
                                appTn++;
                            }
                        }

                        if (engMasks[i] > 0.5f) {
                            int predClass = argmax3(
                                    engLogits[i * NUM_ENGAGEMENT_CLASSES],
                                    engLogits[i * NUM_ENGAGEMENT_CLASSES + 1],
                                    engLogits[i * NUM_ENGAGEMENT_CLASSES + 2]
                            );
                            int actualClass = (int) engLabels[i];
                            if (actualClass < 0 || actualClass >= NUM_ENGAGEMENT_CLASSES) {
                                throw new IllegalStateException(
                                        "Unexpected engagement class index: " + actualClass);
                            }
                            confusion[actualClass][predClass]++;
                            engagementCount++;
                        }
                    }

                    batchLoss.close();
                    predictions.close();
                }
            }
        }

        Double meanLoss = sampleCount > 0 ? weightedLossSum / sampleCount : null;

        int approvalCount = appTp + appFp + appFn + appTn;
        Double approvalAccuracy = approvalCount > 0
                ? (double) (appTp + appTn) / approvalCount
                : null;
        Double approvalF1 = approvalCount > 0
                ? computeBinaryF1(appTp, appFp, appFn)
                : null;

        Double engagementAccuracy = engagementCount > 0
                ? computeEngagementAccuracy(confusion, engagementCount)
                : null;
        Double engagementMacroF1 = engagementCount > 0
                ? computeMacroF1(confusion)
                : null;
        int[][] confusionCopy = engagementCount > 0 ? confusion : null;

        return new EvaluationReport.GroupMetrics(
                sampleCount,
                meanLoss,
                approvalCount,
                approvalAccuracy,
                approvalF1,
                engagementCount,
                engagementAccuracy,
                engagementMacroF1,
                confusionCopy
        );
    }

    private static boolean isSynthetic(DatasetSample sample) {
        return sample.isSynthetic() || sample.getDataSourceType() == DataSourceType.SYNTHETIC_DEMO;
    }

    private static double sigmoid(float logit) {
        return 1.0 / (1.0 + Math.exp(-logit));
    }

    private static int argmax3(float c0, float c1, float c2) {
        if (c0 >= c1 && c0 >= c2) {
            return 0;
        }
        return c1 >= c2 ? 1 : 2;
    }

    private static double computeBinaryF1(int tp, int fp, int fn) {
        int denom = 2 * tp + fp + fn;
        return denom == 0 ? 0.0 : (2.0 * tp) / denom;
    }

    private static double computeEngagementAccuracy(int[][] confusion, int total) {
        int correct = 0;
        for (int c = 0; c < NUM_ENGAGEMENT_CLASSES; c++) {
            correct += confusion[c][c];
        }
        return (double) correct / total;
    }

    private static double computeMacroF1(int[][] confusion) {
        double f1Sum = 0.0;
        int activeClasses = 0;

        for (int c = 0; c < NUM_ENGAGEMENT_CLASSES; c++) {
            int tp = confusion[c][c];
            int fp = 0;
            int fn = 0;
            for (int other = 0; other < NUM_ENGAGEMENT_CLASSES; other++) {
                if (other != c) {
                    fp += confusion[other][c];
                    fn += confusion[c][other];
                }
            }
            if (tp + fp + fn > 0) {
                f1Sum += computeBinaryF1(tp, fp, fn);
                activeClasses++;
            }
        }

        return activeClasses == 0 ? 0.0 : f1Sum / activeClasses;
    }
}