package com.editorial.ai.dto;

public record ArticlePredictionRequest(
        String title,
        String content,
        Boolean hasCover,
        Integer imagesCount,
        Double authorApprovalRate,
        Boolean newAuthor
) {
}