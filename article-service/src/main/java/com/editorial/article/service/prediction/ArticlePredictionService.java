package com.editorial.article.service.prediction;

import com.editorial.article.client.RestAiServiceClient;
import com.editorial.article.dto.article.ArticlePredictionResponseDto;
import com.editorial.article.dto.client.AiPredictionRequest;
import com.editorial.article.dto.client.AiPredictionResponse;
import com.editorial.article.exception.ArticleNotFoundException;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.entity.ArticlePrediction;
import com.editorial.article.model.enums.ArticleStatus;
import com.editorial.article.repository.ArticleImageRepository;
import com.editorial.article.repository.ArticlePredictionRepository;
import com.editorial.article.repository.ArticleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ArticlePredictionService {

    private static final double DEFAULT_NEW_AUTHOR_APPROVAL_RATE = 0.5;
    private static final int MIN_RECOMMENDED_CONTENT_LENGTH = 300;

    private final ArticleRepository articleRepository;
    private final ArticleImageRepository imageRepository;
    private final ArticlePredictionRepository predictionRepository;
    private final RestAiServiceClient aiServiceClient;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onArticleChanged(ArticlePredictionChangedEvent event) {
        recalculateAndSave(event.articleId());
    }

    @Transactional(readOnly = true)
    public ArticlePredictionResponseDto getPrediction(long articleId, long accountId, String role) {
        Article article = articleRepository.findById(articleId)
                .orElseThrow(ArticleNotFoundException::new);

        boolean isPrivileged = "ADMIN".equals(role) || "EDITOR".equals(role);
        boolean isOwner = "AUTHOR".equals(role) && article.getAuthorAccountId() == accountId;
        if (!isPrivileged && !isOwner) {
            throw new AccessDeniedException("Not enough rights to view prediction for this article");
        }

        int imagesCount = imageRepository.countByArticleId(articleId);
        String currentFingerprint = computeFingerprint(article, imagesCount);
        List<String> recommendations = buildRecommendations(article, imagesCount);

        Optional<ArticlePrediction> existingOpt = predictionRepository.findById(articleId);
        if (existingOpt.isEmpty()) {
            return new ArticlePredictionResponseDto(
                    articleId,
                    "PENDING",
                    true,
                    null,
                    null,
                    null,
                    null,
                    Map.of(),
                    recommendations,
                    null,
                    null,
                    null
            );
        }

        ArticlePrediction p = existingOpt.get();
        boolean stale = !p.getInputFingerprint().equals(currentFingerprint);
        Map<String, Double> probs = Map.of(
                "LOW", p.getProbLow(),
                "MEDIUM", p.getProbMedium(),
                "HIGH", p.getProbHigh()
        );

        return new ArticlePredictionResponseDto(
                articleId,
                stale ? "STALE" : "READY",
                stale,
                p.getApprovalProbability(),
                p.isRecommendedApproved(),
                p.getPredictedEngagementLevel(),
                p.getPredictedEngagementScore(),
                probs,
                recommendations,
                p.getModelName(),
                p.getModelVersion(),
                p.getCalculatedAt()
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recalculateAndSave(long articleId) {
        Optional<Article> articleOpt = articleRepository.findById(articleId);
        if (articleOpt.isEmpty()) {
            log.debug("Skipping prediction for deleted article {}", articleId);
            return;
        }

        Article article = articleOpt.get();
        int imagesCount = imageRepository.countByArticleId(articleId);
        String fingerprintBefore = computeFingerprint(article, imagesCount);

        Optional<ArticlePrediction> existing = predictionRepository.findById(articleId);
        if (existing.isPresent() && existing.get().getInputFingerprint().equals(fingerprintBefore)) {
            return;
        }

        AuthorHistoryStats history = computeAuthorHistory(article);
        AiPredictionRequest request = new AiPredictionRequest(
                article.getTitle(),
                article.getContent(),
                article.getCoverObjectKey() != null && !article.getCoverObjectKey().isBlank(),
                imagesCount,
                history.approvalRate(),
                history.newAuthor()
        );

        Optional<AiPredictionResponse> responseOpt = aiServiceClient.predictArticle(request);
        if (responseOpt.isEmpty()) {
            return;
        }

        // Re-check article and fingerprint to prevent overwriting newer edits with stale async results
        Optional<Article> latestOpt = articleRepository.findById(articleId);
        if (latestOpt.isEmpty()) {
            return;
        }
        int latestImagesCount = imageRepository.countByArticleId(articleId);
        String fingerprintAfter = computeFingerprint(latestOpt.get(), latestImagesCount);
        if (!fingerprintBefore.equals(fingerprintAfter)) {
            log.info("Discarding stale prediction for article {} (fingerprint changed during inference)", articleId);
            return;
        }

        AiPredictionResponse response = responseOpt.get();
        Map<String, Double> probs = response.engagementProbabilities() != null
                ? response.engagementProbabilities()
                : Map.of();

        double probLow = probs.getOrDefault("LOW", 0.0);
        double probMedium = probs.getOrDefault("MEDIUM", 0.0);
        double probHigh = probs.getOrDefault("HIGH", 0.0);
        String modelName = response.modelName() != null ? response.modelName() : "editorial-multitask";
        String modelVersion = response.modelEpoch() != null ? response.modelEpoch() : "unknown";
        Instant now = Instant.now();

        ArticlePrediction entity = predictionRepository.findById(articleId).orElse(null);
        if (entity == null) {
            entity = new ArticlePrediction(
                    articleId,
                    response.approvalProbability(),
                    response.recommendedApproved(),
                    response.predictedEngagement(),
                    response.predictedEngagementScore(),
                    probLow,
                    probMedium,
                    probHigh,
                    fingerprintAfter,
                    modelName,
                    modelVersion,
                    now
            );
        } else {
            entity.updateFrom(
                    response.approvalProbability(),
                    response.recommendedApproved(),
                    response.predictedEngagement(),
                    response.predictedEngagementScore(),
                    probLow,
                    probMedium,
                    probHigh,
                    fingerprintAfter,
                    modelName,
                    modelVersion,
                    now
            );
        }
        predictionRepository.save(entity);
    }

    private AuthorHistoryStats computeAuthorHistory(Article article) {
        Instant before = article.getCreatedAt() != null ? article.getCreatedAt() : Instant.now();
        List<ArticleStatus> decided = articleRepository.findDecidedStatusesBefore(
                article.getAuthorAccountId(),
                before
        );
        if (decided.isEmpty()) {
            return new AuthorHistoryStats(DEFAULT_NEW_AUTHOR_APPROVAL_RATE, true);
        }
        long approved = decided.stream().filter(s -> s == ArticleStatus.PUBLISHED).count();
        return new AuthorHistoryStats((double) approved / decided.size(), false);
    }

    private static List<String> buildRecommendations(Article article, int imagesCount) {
        List<String> recs = new ArrayList<>();
        if (article.getCoverObjectKey() == null || article.getCoverObjectKey().isBlank()) {
            recs.add("Добавьте обложку статьи — материалы с обложкой обычно получают более высокую вовлечённость.");
        }
        if (imagesCount == 0) {
            recs.add("Добавьте хотя бы одно изображение в текст для лучшей читаемости.");
        }
        String content = article.getContent() != null ? article.getContent().trim() : "";
        if (content.length() < MIN_RECOMMENDED_CONTENT_LENGTH) {
            recs.add("Текст слишком короткий — раскройте тему подробнее (рекомендуется от " + MIN_RECOMMENDED_CONTENT_LENGTH + " символов).");
        }
        return recs;
    }

    public static String computeFingerprint(Article article, int imagesCount) {
        String raw = String.join("\n",
                article.getTitle() != null ? article.getTitle() : "",
                article.getContent() != null ? article.getContent() : "",
                article.getCoverObjectKey() != null ? article.getCoverObjectKey() : "",
                Integer.toString(imagesCount)
        );
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private record AuthorHistoryStats(double approvalRate, boolean newAuthor) {
    }
}
