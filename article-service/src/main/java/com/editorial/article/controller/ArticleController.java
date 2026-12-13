package com.editorial.article.controller;

import com.editorial.article.dto.article.ArticlePredictionResponseDto;
import com.editorial.article.dto.article.CreateArticleRequest;
import com.editorial.article.dto.article.GetArticlesResponse;
import com.editorial.article.dto.article.PatchArticleRequest;
import com.editorial.article.dto.article.UpdateArticleRequest;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.enums.ArticleStatus;
import com.editorial.article.service.article.ArticleService;
import com.editorial.article.service.prediction.ArticlePredictionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

@RestController
@RequestMapping("/api/articles")
public class ArticleController {
    private final ArticleService service;
    private final ArticlePredictionService predictionService;

    public ArticleController(ArticleService service, ArticlePredictionService predictionService) {
        this.service = service;
        this.predictionService = predictionService;
    }

    @GetMapping
    public ResponseEntity<Page<GetArticlesResponse>> getArticlesPublished(
            @RequestParam(required = false) ArticleStatus status,
            @RequestParam(required = false) Long authorAccountId,
            @Min(0)@RequestParam(name="page", defaultValue = "0") int page,
            @Min(1) @Max(100) @RequestParam(name="size", defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {

        Pageable request = PageRequest.of(page, size, Sort.by("id").ascending());

        String role = jwt == null ? "GUEST" : jwt.getClaimAsString("role");
        return ResponseEntity.ok(service.getAll(request, status, authorAccountId, role));
    }

    @GetMapping("/my")
    public ResponseEntity<Page<Article>> getMyArticles(@Min(0) @RequestParam(name="page", defaultValue = "0") int page,
                                                       @Min(1) @Max(100) @RequestParam(name="size", defaultValue = "20") int size,
                                                       @AuthenticationPrincipal Jwt jwt) {
        Pageable request = PageRequest.of(page, size, Sort.by("createdAt").ascending());

        return ResponseEntity.ok(service.getMy(request, Long.parseLong(jwt.getSubject())));
    }

    @GetMapping("/{id}")
    public GetArticlesResponse getArticleById(@PathVariable long id,
                                  @AuthenticationPrincipal Jwt jwt) {
        String role = jwt == null ? "GUEST" : jwt.getClaimAsString("role");
        long accountId = jwt == null ? 0L : Long.parseLong(jwt.getSubject());
        return service.findById(id, role, accountId);
    }

    @PostMapping
    public ResponseEntity<Article> addArticle(@Valid @RequestBody CreateArticleRequest articleRequest,
                                              @AuthenticationPrincipal Jwt jwt) {
        Long accountId = Long.valueOf(Objects.requireNonNull(jwt.getSubject()));
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(articleRequest, accountId));
    }
    @PutMapping("/{id}")
    public Article updateArticleById(@Valid @RequestBody UpdateArticleRequest request, @PathVariable long id,
                                     @AuthenticationPrincipal Jwt jwt) {
        Long accountId = Long.valueOf(Objects.requireNonNull(jwt.getSubject()));
        String role = jwt.getClaimAsString("role");
        return service.updateById(request, id, accountId, role);
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/{id}")
    public void deleteArticleById(@PathVariable long id, @AuthenticationPrincipal Jwt jwt)
    {
        service.delete(id, Long.parseLong(Objects.requireNonNull(jwt.getSubject())), jwt.getClaimAsString("role"));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<Article> patchArticleById(@Valid @RequestBody PatchArticleRequest request, @PathVariable long id,
                                                    @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(service.patchById(request, id, Long.parseLong(Objects.requireNonNull(jwt.getSubject())), jwt.getClaimAsString("role")));
    }

    @PostMapping("/{id}/submit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void submitForReview(@PathVariable long id,
                                                @AuthenticationPrincipal Jwt jwt) {
        service.submitForReview(id, Long.parseLong(jwt.getSubject()));
    }

    @PostMapping("/{id}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable long id,
                        @AuthenticationPrincipal Jwt jwt) {
        service.archiveArticle(id, Long.parseLong(jwt.getSubject()), jwt.getClaimAsString("role"));
    }

    @GetMapping("/{id}/prediction")
    public ResponseEntity<ArticlePredictionResponseDto> getArticlePrediction(
            @PathVariable long id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        String role = jwt.getClaimAsString("role");
        long accountId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));
        return ResponseEntity.ok(predictionService.getPrediction(id, accountId, role));
    }

    @PostMapping("/{id}/withdraw-from-review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable long id,
                         @AuthenticationPrincipal Jwt jwt) {
        service.withdrawReview(id, Long.parseLong(jwt.getSubject()), jwt.getClaimAsString("role"));
    }
}
