package com.editorial.ai.service.training;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.DataType;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.Parameter;
import ai.djl.training.ParameterStore;
import ai.djl.training.initializer.Initializer;
import ai.djl.training.initializer.XavierInitializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MultiTaskArticleBlockTest {

    @Test
    void forwardProducesExpectedShapesAndIgnoresPadTokens() {
        try (NDManager manager = NDManager.newBaseManager()) {
            MultiTaskArticleBlock block = new MultiTaskArticleBlock(100);
            block.setInitializer(new XavierInitializer(), Parameter.Type.WEIGHT);
            block.setInitializer(Initializer.ZEROS, Parameter.Type.BIAS);
            block.initialize(
                    manager,
                    DataType.FLOAT32,
                    new Shape(2, 16),
                    new Shape(2, 16),
                    new Shape(2, 8)
            );

            // Оба примера одинаковы на первых 5 реальных токенах,
            // но отличаются мусорными ID в зоне <pad> (индексы 5..15).
            long[][] tokenIdsData = {
                    {12, 34, 2, 56, 78, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
                    {12, 34, 2, 56, 78, 99, 88, 77, 66, 55, 44, 33, 22, 11, 9, 5}
            };
            float[][] maskData = {
                    {1f, 1f, 1f, 1f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f},
                    {1f, 1f, 1f, 1f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f}
            };
            float[][] metaData = {
                    {0.1f, -0.2f, 0.3f, -0.4f, 1.0f, 0.5f, 0.8f, 0.0f},
                    {0.1f, -0.2f, 0.3f, -0.4f, 1.0f, 0.5f, 0.8f, 0.0f}
            };

            NDArray tokenIds = manager.create(tokenIdsData);
            NDArray attentionMask = manager.create(maskData);
            NDArray metaFeatures = manager.create(metaData);

            ParameterStore parameterStore = new ParameterStore(manager, false);
            NDList outputs = block.forward(
                    parameterStore,
                    new NDList(tokenIds, attentionMask, metaFeatures),
                    false
            );

            assertEquals(2, outputs.size());

            NDArray approvalLogit = outputs.get(0);
            NDArray engagementLogits = outputs.get(1);

            assertEquals(new Shape(2, 1), approvalLogit.getShape());
            assertEquals(new Shape(2, 3), engagementLogits.getShape());

            float[] appValues = approvalLogit.toFloatArray();
            float[] engValues = engagementLogits.toFloatArray();

            for (float v : appValues) {
                assertFalse(Float.isNaN(v) || Float.isInfinite(v));
            }
            for (float v : engValues) {
                assertFalse(Float.isNaN(v) || Float.isInfinite(v));
            }

            // При одинаковых реальных токенах и мета-признаках выход не должен зависеть от значений на PAD-позициях
            assertEquals(appValues[0], appValues[1], 1e-5f);
            assertArrayEquals(
                    new float[]{engValues[0], engValues[1], engValues[2]},
                    new float[]{engValues[3], engValues[4], engValues[5]},
                    1e-5f
            );
        }
    }
}