package com.editorial.article.dto.client;

import java.util.Map;

public record AiPredictionResponse(
        double approvalProbability,
        boolean recommendedApproved,
        String predictedEngagement,
        Double predictedEngagementScore,
        Map<String, Double> engagementProbabilities,
        String modelName,
        String modelEpoch
) {
}
