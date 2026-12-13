package com.editorial.article.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "article_predictions")
public class ArticlePrediction {

    @Id
    @Column(name = "article_id")
    private long articleId;

    @Column(name = "approval_probability", nullable = false)
    private double approvalProbability;

    @Column(name = "recommended_approved", nullable = false)
    private boolean recommendedApproved;

    @Column(name = "predicted_engagement_level", nullable = false, length = 16)
    private String predictedEngagementLevel;

    @Column(name = "predicted_engagement_score")
    private Double predictedEngagementScore;

    @Column(name = "prob_low", nullable = false)
    private double probLow;

    @Column(name = "prob_medium", nullable = false)
    private double probMedium;

    @Column(name = "prob_high", nullable = false)
    private double probHigh;

    @Column(name = "input_fingerprint", nullable = false, length = 64)
    private String inputFingerprint;

    @Column(name = "model_name", nullable = false, length = 100)
    private String modelName;

    @Column(name = "model_version", nullable = false, length = 100)
    private String modelVersion;

    @Column(name = "calculated_at", nullable = false)
    private Instant calculatedAt;

    protected ArticlePrediction() {
    }

    public ArticlePrediction(
            long articleId,
            double approvalProbability,
            boolean recommendedApproved,
            String predictedEngagementLevel,
            Double predictedEngagementScore,
            double probLow,
            double probMedium,
            double probHigh,
            String inputFingerprint,
            String modelName,
            String modelVersion,
            Instant calculatedAt
    ) {
        this.articleId = articleId;
        this.approvalProbability = approvalProbability;
        this.recommendedApproved = recommendedApproved;
        this.predictedEngagementLevel = predictedEngagementLevel;
        this.predictedEngagementScore = predictedEngagementScore;
        this.probLow = probLow;
        this.probMedium = probMedium;
        this.probHigh = probHigh;
        this.inputFingerprint = inputFingerprint;
        this.modelName = modelName;
        this.modelVersion = modelVersion;
        this.calculatedAt = calculatedAt;
    }

    public long getArticleId() {
        return articleId;
    }

    public double getApprovalProbability() {
        return approvalProbability;
    }

    public boolean isRecommendedApproved() {
        return recommendedApproved;
    }

    public String getPredictedEngagementLevel() {
        return predictedEngagementLevel;
    }

    public Double getPredictedEngagementScore() {
        return predictedEngagementScore;
    }

    public double getProbLow() {
        return probLow;
    }

    public double getProbMedium() {
        return probMedium;
    }

    public double getProbHigh() {
        return probHigh;
    }

    public String getInputFingerprint() {
        return inputFingerprint;
    }

    public String getModelName() {
        return modelName;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public Instant getCalculatedAt() {
        return calculatedAt;
    }

    public void updateFrom(
            double approvalProbability,
            boolean recommendedApproved,
            String predictedEngagementLevel,
            Double predictedEngagementScore,
            double probLow,
            double probMedium,
            double probHigh,
            String inputFingerprint,
            String modelName,
            String modelVersion,
            Instant calculatedAt
    ) {
        this.approvalProbability = approvalProbability;
        this.recommendedApproved = recommendedApproved;
        this.predictedEngagementLevel = predictedEngagementLevel;
        this.predictedEngagementScore = predictedEngagementScore;
        this.probLow = probLow;
        this.probMedium = probMedium;
        this.probHigh = probHigh;
        this.inputFingerprint = inputFingerprint;
        this.modelName = modelName;
        this.modelVersion = modelVersion;
        this.calculatedAt = calculatedAt;
    }
}
