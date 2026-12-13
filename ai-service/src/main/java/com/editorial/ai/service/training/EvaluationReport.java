package com.editorial.ai.service.training;

public record EvaluationReport(
        GroupMetrics realAndPublic,
        GroupMetrics synthetic
) {
    public record GroupMetrics(
            int sampleCount,
            Double meanLoss,
            int approvalCount,
            Double approvalAccuracy,
            Double approvalF1,
            int engagementCount,
            Double engagementAccuracy,
            Double engagementMacroF1,
            int[][] engagementConfusionMatrix
    ) {
    }
}