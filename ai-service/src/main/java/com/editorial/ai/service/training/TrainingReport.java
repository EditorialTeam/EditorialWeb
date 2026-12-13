package com.editorial.ai.service.training;

import java.util.List;

public record TrainingReport(
        String trainedAt,
        String architecture,
        boolean gruReplacementAllowed,
        int vocabSize,
        int maxSeqLen,
        int metaFeaturesDim,
        Hyperparameters hyperparameters,
        int bestEpoch,
        double bestValidationLoss,
        boolean earlyStopped,
        String modelDir,
        String modelName,
        List<EpochLog> epochs,
        EvaluationReport bestCheckpointTrain,
        EvaluationReport bestCheckpointValidation,
        EvaluationReport bestCheckpointTest,
        String evaluationNote
) {
    public record Hyperparameters(
            long seed,
            int batchSize,
            float learningRate,
            int maxEpochs,
            int earlyStoppingPatience,
            float approvalLossWeight,
            float engagementLossWeight,
            float gradClipNorm
    ) {
    }

    public record EpochLog(
            int epoch,
            double trainBatchMeanLoss,
            EvaluationReport validation
    ) {
    }
}