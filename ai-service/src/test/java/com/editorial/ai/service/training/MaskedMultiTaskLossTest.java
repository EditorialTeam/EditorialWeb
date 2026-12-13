package com.editorial.ai.service.training;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MaskedMultiTaskLossTest {

    @Test
    void masksOutMissingApprovalTargets() {
        MaskedMultiTaskLoss loss = new MaskedMultiTaskLoss(1.0f, 1.0f);

        try (NDManager manager = NDManager.newBaseManager()) {
            NDArray engagementLogits = manager.create(new float[][]{
                    {1.0f, 0.0f, -1.0f},
                    {-0.5f, 2.0f, 0.5f}
            });
            NDArray engagementLabel = manager.create(new long[][]{{0L}, {1L}});
            NDArray engagementMask = manager.create(new float[][]{{1f}, {1f}});
            NDArray zeroApprovalMask = manager.create(new float[][]{{0f}, {0f}});

            NDArray lossA = loss.evaluate(
                    new NDList(
                            manager.create(new float[][]{{1f}, {0f}}),
                            zeroApprovalMask,
                            engagementLabel,
                            engagementMask
                    ),
                    new NDList(
                            manager.create(new float[][]{{2.5f}, {-1.5f}}),
                            engagementLogits
                    )
            );

            NDArray lossB = loss.evaluate(
                    new NDList(
                            manager.create(new float[][]{{0f}, {1f}}),
                            zeroApprovalMask,
                            engagementLabel,
                            engagementMask
                    ),
                    new NDList(
                            manager.create(new float[][]{{-10.0f}, {10.0f}}),
                            engagementLogits
                    )
            );

            assertEquals(lossA.getFloat(), lossB.getFloat(), 1e-6f);
        }
    }

    @Test
    void masksOutMissingEngagementTargets() {
        MaskedMultiTaskLoss loss = new MaskedMultiTaskLoss(1.0f, 1.0f);

        try (NDManager manager = NDManager.newBaseManager()) {
            NDArray approvalLogit = manager.create(new float[][]{{1.2f}, {-0.7f}});
            NDArray approvalLabel = manager.create(new float[][]{{1f}, {0f}});
            NDArray approvalMask = manager.create(new float[][]{{1f}, {1f}});
            NDArray zeroEngagementMask = manager.create(new float[][]{{0f}, {0f}});

            NDArray lossA = loss.evaluate(
                    new NDList(
                            approvalLabel,
                            approvalMask,
                            manager.create(new long[][]{{0L}, {2L}}),
                            zeroEngagementMask
                    ),
                    new NDList(
                            approvalLogit,
                            manager.create(new float[][]{{3.0f, -1.0f, 0.0f}, {0.1f, 0.2f, 5.0f}})
                    )
            );

            NDArray lossB = loss.evaluate(
                    new NDList(
                            approvalLabel,
                            approvalMask,
                            manager.create(new long[][]{{2L}, {1L}}),
                            zeroEngagementMask
                    ),
                    new NDList(
                            approvalLogit,
                            manager.create(new float[][]{{-5.0f, 4.0f, 2.0f}, {8.0f, -2.0f, 0.0f}})
                    )
            );

            assertEquals(lossA.getFloat(), lossB.getFloat(), 1e-6f);
        }
    }

    @Test
    void returnsZeroWhenAllTargetsMaskedOut() {
        MaskedMultiTaskLoss loss = new MaskedMultiTaskLoss(1.0f, 1.0f);

        try (NDManager manager = NDManager.newBaseManager()) {
            NDArray result = loss.evaluate(
                    new NDList(
                            manager.create(new float[][]{{1f}, {0f}}),
                            manager.create(new float[][]{{0f}, {0f}}),
                            manager.create(new long[][]{{1L}, {2L}}),
                            manager.create(new float[][]{{0f}, {0f}})
                    ),
                    new NDList(
                            manager.create(new float[][]{{5.0f}, {-5.0f}}),
                            manager.create(new float[][]{{1.0f, 2.0f, 3.0f}, {-1.0f, 0.0f, 1.0f}})
                    )
            );

            float value = result.getFloat();
            assertFalse(Float.isNaN(value) || Float.isInfinite(value));
            assertEquals(0.0f, value, 1e-6f);
        }
    }

    @Test
    void computesWeightedBceAndCrossEntropyExactValue() {
        MaskedMultiTaskLoss loss = new MaskedMultiTaskLoss(1.0f, 0.5f);

        try (NDManager manager = NDManager.newBaseManager()) {
            // logit=0, label=1 -> BCE = ln(2)
            // logits=[0,0,0], class=2 -> CE = ln(3)
            NDArray result = loss.evaluate(
                    new NDList(
                            manager.create(new float[][]{{1f}}),
                            manager.create(new float[][]{{1f}}),
                            manager.create(new long[][]{{2L}}),
                            manager.create(new float[][]{{1f}})
                    ),
                    new NDList(
                            manager.create(new float[][]{{0.0f}}),
                            manager.create(new float[][]{{0.0f, 0.0f, 0.0f}})
                    )
            );

            float expected = (float) (Math.log(2.0) + 0.5 * Math.log(3.0));
            assertEquals(expected, result.getFloat(), 1e-5f);
        }
    }
}