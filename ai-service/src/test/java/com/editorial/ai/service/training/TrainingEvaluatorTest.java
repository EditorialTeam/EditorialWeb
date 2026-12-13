package com.editorial.ai.service.training;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.DataType;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.AbstractBlock;
import ai.djl.training.ParameterStore;
import ai.djl.training.dataset.ArrayDataset;
import ai.djl.training.dataset.RandomAccessDataset;
import ai.djl.util.PairList;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainingEvaluatorTest {

    @Test
    void separatesRealPublicAndSyntheticMetricsAndHandlesMissingApproval() throws Exception {
        TrainingEvaluator evaluator = new TrainingEvaluator();
        MaskedMultiTaskLoss loss = new MaskedMultiTaskLoss(1.0f, 1.0f);

        DatasetSample pub0 = DatasetSample.builder()
                .id("1")
                .dataSourceType(DataSourceType.PUBLIC_CORPUS)
                .synthetic(false)
                .hasApprovalTarget(false)
                .approvalLabel(null)
                .hasEngagementTarget(true)
                .engagementLevel(EngagementLevel.LOW)
                .build();

        DatasetSample pub1 = DatasetSample.builder()
                .id("2")
                .dataSourceType(DataSourceType.PUBLIC_CORPUS)
                .synthetic(false)
                .hasApprovalTarget(false)
                .approvalLabel(null)
                .hasEngagementTarget(true)
                .engagementLevel(EngagementLevel.HIGH)
                .build();

        DatasetSample syn2 = DatasetSample.builder()
                .id("3")
                .dataSourceType(DataSourceType.SYNTHETIC_DEMO)
                .synthetic(true)
                .hasApprovalTarget(true)
                .approvalLabel(1)
                .hasEngagementTarget(true)
                .engagementLevel(EngagementLevel.MEDIUM)
                .build();

        DatasetSample syn3 = DatasetSample.builder()
                .id("4")
                .dataSourceType(DataSourceType.SYNTHETIC_DEMO)
                .synthetic(true)
                .hasApprovalTarget(true)
                .approvalLabel(0)
                .hasEngagementTarget(true)
                .engagementLevel(EngagementLevel.LOW)
                .build();

        try (NDManager manager = NDManager.newBaseManager()) {
            DeterministicTestBlock block = new DeterministicTestBlock();

            EvaluationReport report = evaluator.evaluate(
                    block,
                    manager,
                    List.of(pub0, pub1, syn2, syn3),
                    group -> buildArrayDataset(manager, group),
                    loss
            );

            // Real / Public: нет approval-таргетов, engagement accuracy = 1/2 (pub0 верно LOW, pub1 ошибся MEDIUM вместо HIGH)
            EvaluationReport.GroupMetrics real = report.realAndPublic();
            assertNotNull(real);
            assertEquals(2, real.sampleCount());
            assertNotNull(real.meanLoss());
            assertTrue(real.meanLoss() > 0.0);
            assertEquals(0, real.approvalCount());
            assertNull(real.approvalAccuracy());
            assertNull(real.approvalF1());
            assertEquals(2, real.engagementCount());
            assertEquals(0.5, real.engagementAccuracy(), 1e-6);
            assertEquals(1, real.engagementConfusionMatrix()[0][0]); // actual LOW, pred LOW
            assertEquals(1, real.engagementConfusionMatrix()[2][1]); // actual HIGH, pred MEDIUM

            // Synthetic: оба таргета есть, все предсказания верны
            EvaluationReport.GroupMetrics syn = report.synthetic();
            assertNotNull(syn);
            assertEquals(2, syn.sampleCount());
            assertEquals(2, syn.approvalCount());
            assertEquals(1.0, syn.approvalAccuracy(), 1e-6);
            assertEquals(1.0, syn.approvalF1(), 1e-6);
            assertEquals(2, syn.engagementCount());
            assertEquals(1.0, syn.engagementAccuracy(), 1e-6);
            assertEquals(1.0, syn.engagementMacroF1(), 1e-6);
        }
    }

    @Test
    void returnsNullSyntheticGroupWhenValidationHasOnlyPublicCorpus() throws Exception {
        TrainingEvaluator evaluator = new TrainingEvaluator();
        MaskedMultiTaskLoss loss = new MaskedMultiTaskLoss(1.0f, 1.0f);

        DatasetSample pubOnly = DatasetSample.builder()
                .id("1")
                .dataSourceType(DataSourceType.PUBLIC_CORPUS)
                .synthetic(false)
                .hasApprovalTarget(false)
                .hasEngagementTarget(true)
                .engagementLevel(EngagementLevel.LOW)
                .build();

        try (NDManager manager = NDManager.newBaseManager()) {
            EvaluationReport report = evaluator.evaluate(
                    new DeterministicTestBlock(),
                    manager,
                    List.of(pubOnly),
                    group -> buildArrayDataset(manager, group),
                    loss
            );

            assertNotNull(report.realAndPublic());
            assertNull(report.synthetic());
        }
    }

    private static RandomAccessDataset buildArrayDataset(NDManager manager, List<DatasetSample> group) {
        int n = group.size();
        long[][] tokenIds = new long[n][4];
        float[][] masks = new float[n][4];
        float[][] meta = new float[n][8];
        float[][] appLabels = new float[n][1];
        float[][] appMasks = new float[n][1];
        long[][] engLabels = new long[n][1];
        float[][] engMasks = new float[n][1];

        for (int i = 0; i < n; i++) {
            DatasetSample s = group.get(i);
            meta[i][0] = Float.parseFloat(s.getId()); // передаём id, чтобы тестовый блок выдал детерминированные логиты
            appLabels[i][0] = s.getApprovalLabel() != null ? s.getApprovalLabel() : 0f;
            appMasks[i][0] = s.isHasApprovalTarget() ? 1f : 0f;
            engLabels[i][0] = s.getEngagementLevel() != null ? s.getEngagementLevel().ordinal() : 0L;
            engMasks[i][0] = s.isHasEngagementTarget() ? 1f : 0f;
        }

        return new ArrayDataset.Builder()
                .setData(manager.create(tokenIds), manager.create(masks), manager.create(meta))
                .optLabels(manager.create(appLabels), manager.create(appMasks),
                        manager.create(engLabels), manager.create(engMasks))
                .setSampling(2, false)
                .build();
    }

    private static final class DeterministicTestBlock extends AbstractBlock {

        private DeterministicTestBlock() {
            super((byte) 1);
        }

        @Override
        protected NDList forwardInternal(
                ParameterStore parameterStore,
                NDList inputs,
                boolean training,
                PairList<String, Object> params
        ) {
            NDArray meta = inputs.get(2);
            NDManager mgr = meta.getManager();
            int batch = (int) meta.getShape().get(0);
            float[] flatMeta = meta.toFloatArray();

            float[][] appLogits = new float[batch][1];
            float[][] engLogits = new float[batch][3];

            for (int i = 0; i < batch; i++) {
                int id = Math.round(flatMeta[i * 8]);
                switch (id) {
                    case 1 -> { // pub0: pred LOW
                        appLogits[i][0] = 0.0f;
                        engLogits[i] = new float[]{5.0f, 0.0f, 0.0f};
                    }
                    case 2 -> { // pub1: pred MEDIUM (ошибка, actual HIGH)
                        appLogits[i][0] = 0.0f;
                        engLogits[i] = new float[]{0.0f, 5.0f, 0.0f};
                    }
                    case 3 -> { // syn2: pred approve=1, MEDIUM
                        appLogits[i][0] = 4.0f;
                        engLogits[i] = new float[]{0.0f, 4.0f, 0.0f};
                    }
                    case 4 -> { // syn3: pred approve=0, LOW
                        appLogits[i][0] = -4.0f;
                        engLogits[i] = new float[]{4.0f, 0.0f, 0.0f};
                    }
                    default -> throw new IllegalStateException("Unexpected test id: " + id);
                }
            }

            return new NDList(mgr.create(appLogits), mgr.create(engLogits));
        }

        @Override
        protected void initializeChildBlocks(NDManager manager, DataType dataType, Shape... inputShapes) {
        }

        @Override
        public Shape[] getOutputShapes(Shape[] inputShapes) {
            long batch = inputShapes[0].get(0);
            return new Shape[]{new Shape(batch, 1), new Shape(batch, 3)};
        }
    }
}