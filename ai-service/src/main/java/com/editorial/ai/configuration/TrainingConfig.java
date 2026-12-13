package com.editorial.ai.configuration;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "training")
public class TrainingConfig {

    private long seed = 42L;
    private int batchSize = 64;
    private float learningRate = 0.001f;
    private int maxEpochs = 15;
    private int earlyStoppingPatience = 3;
    private float approvalLossWeight = 1.0f;
    private float engagementLossWeight = 1.0f;
    private float gradClipNorm = 5.0f;
    private String processedDir = "data/processed";
    private String artifactsDir = "artifacts";
    private String modelDir = "artifacts/model";
    private String modelName = "editorial-multitask";
    private boolean gruReplacementAllowed = true;

    @PostConstruct
    void validate() {
        if (batchSize <= 0) {
            throw new IllegalStateException("training.batch_size must be > 0");
        }
        if (learningRate <= 0f) {
            throw new IllegalStateException("training.learning_rate must be > 0");
        }
        if (maxEpochs <= 0) {
            throw new IllegalStateException("training.max_epochs must be > 0");
        }
        if (earlyStoppingPatience <= 0) {
            throw new IllegalStateException("training.early_stopping_patience must be > 0");
        }
        if (approvalLossWeight < 0f || engagementLossWeight < 0f
                || (approvalLossWeight == 0f && engagementLossWeight == 0f)) {
            throw new IllegalStateException("At least one loss weight must be > 0 and weights must be >= 0");
        }
        if (gradClipNorm < 0f) {
            throw new IllegalStateException("training.grad_clip_norm must be >= 0");
        }
        if (isBlank(processedDir) || isBlank(artifactsDir) || isBlank(modelDir) || isBlank(modelName)) {
            throw new IllegalStateException("training paths and model_name must not be blank");
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}