package com.editorial.ai.dto;

public record ModelStatusResponse(
        boolean ready,
        String modelName,
        String modelEpoch,
        Integer vocabSize,
        Integer maxSeqLen,
        String message
) {
}