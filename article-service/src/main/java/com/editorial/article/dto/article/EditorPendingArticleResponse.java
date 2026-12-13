package com.editorial.article.dto.article;

import com.editorial.article.model.enums.ArticleStatus;

import java.time.Instant;

public record EditorPendingArticleResponse(
        long id,
        String title,
        String content,
        long authorAccountId,
        ArticleStatus status,
        Instant createdAt,
        Instant updatedAt,
        String coverObjectKey,
        Double approvalProbability,
        Double riskScore,
        String predictedEngagementLevel,
        Double predictedEngagementScore,
        String predictionStatus,
        boolean stale,
        String modelVersion,
        Instant calculatedAt
) {
}
