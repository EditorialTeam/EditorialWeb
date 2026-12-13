package com.editorial.article.dto.article;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ArticlePredictionResponseDto(
        long articleId,
        String status,
        boolean stale,
        Double approvalProbability,
        Boolean recommendedApproved,
        String predictedEngagementLevel,
        Double predictedEngagementScore,
        Map<String, Double> engagementProbabilities,
        List<String> recommendations,
        String modelName,
        String modelVersion,
        Instant calculatedAt
) {
}
