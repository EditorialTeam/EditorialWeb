package com.editorial.ai.dto;

import com.editorial.ai.model.enums.EngagementLevel;

import java.util.Map;

public record ArticlePredictionResponse(
        double approvalProbability,
        boolean recommendedApproved,
        EngagementLevel predictedEngagement,
        double predictedEngagementScore,
        Map<EngagementLevel, Double> engagementProbabilities,
        String modelName,
        String modelEpoch
) {
}