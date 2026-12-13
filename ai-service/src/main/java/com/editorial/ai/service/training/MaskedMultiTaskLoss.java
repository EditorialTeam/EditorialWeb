package com.editorial.ai.service.training;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.types.DataType;
import ai.djl.training.loss.Loss;

public class MaskedMultiTaskLoss extends Loss {

    private final float approvalWeight;
    private final float engagementWeight;

    public MaskedMultiTaskLoss() {
        this("MaskedMultiTaskLoss", 1.0f, 1.0f);
    }

    public MaskedMultiTaskLoss(float approvalWeight, float engagementWeight) {
        this("MaskedMultiTaskLoss", approvalWeight, engagementWeight);
    }

    public MaskedMultiTaskLoss(String name, float approvalWeight, float engagementWeight) {
        super(name);
        if (approvalWeight < 0f || engagementWeight < 0f) {
            throw new IllegalArgumentException("Loss weights must be >= 0");
        }
        if (approvalWeight == 0f && engagementWeight == 0f) {
            throw new IllegalArgumentException("At least one loss weight must be > 0");
        }
        this.approvalWeight = approvalWeight;
        this.engagementWeight = engagementWeight;
    }

    @Override
    public NDArray evaluate(NDList labels, NDList predictions) {
        if (predictions.size() != 2) {
            throw new IllegalArgumentException("Expected 2 prediction tensors, got: " + predictions.size());
        }
        if (labels.size() != 4) {
            throw new IllegalArgumentException("Expected 4 label tensors, got: " + labels.size());
        }

        NDArray approvalLogit = predictions.get(0).reshape(-1, 1);
        NDArray engagementLogits = predictions.get(1);

        NDArray approvalLabel = labels.get(0).reshape(-1, 1).toType(DataType.FLOAT32, false);
        NDArray approvalMask = labels.get(1).reshape(-1, 1).toType(DataType.FLOAT32, false);

        NDArray engagementLabel = labels.get(2).reshape(-1).toType(DataType.INT64, false);
        NDArray engagementMask = labels.get(3).reshape(-1).toType(DataType.FLOAT32, false);

        NDArray perSampleBce = approvalLogit.maximum(0.0f)
                .sub(approvalLogit.mul(approvalLabel))
                .add(approvalLogit.abs().neg().exp().add(1.0f).log());

        NDArray validApprovalCount = approvalMask.sum().maximum(1.0f);
        NDArray approvalLoss = perSampleBce.mul(approvalMask).sum().div(validApprovalCount);

        NDArray logProbs = engagementLogits.logSoftmax(1);
        NDArray oneHot = engagementLabel.oneHot(3).toType(DataType.FLOAT32, false);
        NDArray perSampleCe = logProbs.mul(oneHot).sum(new int[]{1}).neg();

        NDArray validEngagementCount = engagementMask.sum().maximum(1.0f);
        NDArray engagementLoss = perSampleCe.mul(engagementMask).sum().div(validEngagementCount);

        return approvalLoss.mul(approvalWeight).add(engagementLoss.mul(engagementWeight));
    }

    public float getApprovalWeight() {
        return approvalWeight;
    }

    public float getEngagementWeight() {
        return engagementWeight;
    }
}