package com.editorial.article.service.prediction;

import com.editorial.article.client.RestAiServiceClient;
import com.editorial.article.dto.article.ArticlePredictionResponseDto;
import com.editorial.article.dto.client.AiPredictionResponse;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.entity.ArticlePrediction;
import com.editorial.article.model.enums.ArticleStatus;
import com.editorial.article.repository.ArticleImageRepository;
import com.editorial.article.repository.ArticlePredictionRepository;
import com.editorial.article.repository.ArticleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticlePredictionServiceTest {

    @Mock
    private ArticleRepository articleRepository;
    @Mock
    private ArticleImageRepository imageRepository;
    @Mock
    private ArticlePredictionRepository predictionRepository;
    @Mock
    private RestAiServiceClient aiServiceClient;

    @InjectMocks
    private ArticlePredictionService predictionService;

    @Test
    void getPredictionDeniesOtherAuthorForUnpublishedArticle() {
        Article article = new Article("Title", "Body text", 10L, ArticleStatus.DRAFT);
        article.setId(1L);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(article));

        assertThatThrownBy(() -> predictionService.getPrediction(1L, 99L, "AUTHOR"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void getPredictionAllowsOwnerAndMarksPendingWhenNotCalculatedYet() {
        Article article = new Article("Title", "Short body", 10L, ArticleStatus.DRAFT);
        article.setId(1L);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(article));
        when(imageRepository.countByArticleId(1L)).thenReturn(0);
        when(predictionRepository.findById(1L)).thenReturn(Optional.empty());

        ArticlePredictionResponseDto dto = predictionService.getPrediction(1L, 10L, "AUTHOR");

        assertThat(dto.status()).isEqualTo("PENDING");
        assertThat(dto.stale()).isTrue();
        assertThat(dto.recommendations()).isNotEmpty();
    }

    @Test
    void getPredictionAllowsEditorAndDetectsStalePrediction() {
        Article article = new Article("Updated Title", "Body text", 10L, ArticleStatus.PENDING_REVIEW);
        article.setId(1L);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(article));
        when(imageRepository.countByArticleId(1L)).thenReturn(1);
        when(predictionRepository.findById(1L)).thenReturn(Optional.of(new ArticlePrediction(
                1L, 0.8, true, "MEDIUM", 14.5, 0.1, 0.7, 0.2,
                "outdated-fingerprint", "editorial-multitask", "epoch-2", Instant.now()
        )));

        ArticlePredictionResponseDto dto = predictionService.getPrediction(1L, 200L, "EDITOR");

        assertThat(dto.status()).isEqualTo("STALE");
        assertThat(dto.stale()).isTrue();
        assertThat(dto.approvalProbability()).isEqualTo(0.8);
    }

    @Test
    void recalculateAndSaveDiscardsStaleInferenceWhenArticleChangesMidFlight() {
        Article before = new Article("Old Title", "Old Body", 10L, ArticleStatus.DRAFT);
        before.setId(1L);
        Article after = new Article("New Title", "New Body", 10L, ArticleStatus.DRAFT);
        after.setId(1L);

        when(articleRepository.findById(1L)).thenReturn(Optional.of(before), Optional.of(after));
        when(imageRepository.countByArticleId(1L)).thenReturn(0);
        when(predictionRepository.findById(1L)).thenReturn(Optional.empty());
        when(articleRepository.findDecidedStatusesBefore(any(Long.class), any(Instant.class)))
                .thenReturn(List.of());
        when(aiServiceClient.predictArticle(any())).thenReturn(Optional.of(new AiPredictionResponse(
                0.75, true, "HIGH", 92.3, Map.of("LOW", 0.1, "MEDIUM", 0.2, "HIGH", 0.7),
                "editorial-multitask", "epoch-2"
        )));

        predictionService.recalculateAndSave(1L);

        verify(predictionRepository, never()).save(any());
    }
}
