package com.editorial.article.dto.client;

public record AiPredictionRequest(
        String title,
        String content,
        Boolean hasCover,
        Integer imagesCount,
        Double authorApprovalRate,
        Boolean newAuthor
) {
}
