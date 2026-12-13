package com.editorial.article.service.article;

import com.editorial.article.client.UserProfileClient;
import com.editorial.article.dto.article.CreateArticleRequest;
import com.editorial.article.dto.article.EditorPendingArticleResponse;
import com.editorial.article.dto.article.GetArticlesResponse;
import com.editorial.article.dto.article.PatchArticleRequest;
import com.editorial.article.dto.article.UpdateArticleRequest;
import com.editorial.article.dto.client.UserProfileInfoDto;
import com.editorial.article.exception.ArticleNotFoundException;
import com.editorial.article.exception.IncorrectArticleStatusException;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.entity.ArticlePrediction;
import com.editorial.article.model.enums.ArticleStatus;
import com.editorial.article.model.enums.ModerationDecision;
import com.editorial.article.repository.ArticleImageRepository;
import com.editorial.article.repository.ArticleRepository;
import com.editorial.article.repository.specification.ArticleSpecifications;
import com.editorial.article.service.prediction.ArticlePredictionChangedEvent;
import com.editorial.article.service.prediction.ArticlePredictionService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ArticleService {
    private final ArticleRepository repository;
    private final ArticleImageRepository imageRepository;
    private final UserProfileClient userProfileClient;
    private final ApplicationEventPublisher eventPublisher;

    public ArticleService(
            ArticleRepository repository,
            ArticleImageRepository imageRepository,
            UserProfileClient userProfileClient,
            ApplicationEventPublisher eventPublisher
    ) {
        this.userProfileClient = userProfileClient;
        this.repository = repository;
        this.imageRepository = imageRepository;
        this.eventPublisher = eventPublisher;
    }

    private void publishPredictionChanged(long articleId) {
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new ArticlePredictionChangedEvent(articleId));
        }
    }

    private void checkIfEditable(Article article, long accountId, String role) {
        if (role.equals("AUTHOR") && article.getStatus().name().equals("PENDING_REVIEW")
                && article.getAuthorAccountId() == accountId)
            throw new AccessDeniedException("Article is in review");
    }

    private void checkIfAccessible(Article article, long accountId, String role) {
        boolean isPrivileged = role.equals("ADMIN") || role.equals("EDITOR");
        boolean isOwnArticle = (article.getAuthorAccountId() == accountId) && (role.equals("AUTHOR"));

        if (!isPrivileged && !isOwnArticle)
            throw new AccessDeniedException("Not enough rights");
    }

    @Transactional(readOnly = true)
    @Cacheable(
            cacheNames = "publishedArticles",
            key = "{#request.pageNumber, #request.pageSize, #request.sort.toString(), #accountId}",
            condition = "#role != null && !'ADMIN'.equals(#role) && !'EDITOR'.equals(#role)"
    )
    public Page<GetArticlesResponse> getAll(Pageable request, ArticleStatus status, Long accountId, String role) {

        if (!role.equals("ADMIN") && !role.equals("EDITOR")) {
            status = ArticleStatus.PUBLISHED;
        }

        Specification<Article> specification = Specification.<Article>unrestricted()
                .and(ArticleSpecifications.hasAuthorAccountId(accountId))
                .and(ArticleSpecifications.hasStatus(status));

        Page<Article> articles = repository.findAll(specification, request);

        Set<Long> authorIds = articles.getContent().stream().map(Article::getAuthorAccountId)
                .collect(Collectors.toSet());

        Map<Long, UserProfileInfoDto> userProfiles = userProfileClient.getUserProfileInfo(authorIds);

        return articles.map(article -> new GetArticlesResponse(article.getId(),
                article.getTitle(),
                article.getContent(),
                article.getCoverObjectKey(),
                Collections.singletonMap(article.getAuthorAccountId(), userProfiles.get(article.getAuthorAccountId())),
                article.getStatus(),
                article.getCreatedAt(),
                article.getPublishedAt(),
                article.getRejectionReason()));
    }

    @Transactional(readOnly = true)
    public Page<Article> getMy(Pageable request, long accountId) {
        return repository.findAllByAuthorAccountId(accountId, request);
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "articleById", key = "#id", unless = "#result.status().name() != 'PUBLISHED'")
    public GetArticlesResponse findById(long id, String role, long accountId) {
        Article article = repository.findById(id)
                .orElseThrow(ArticleNotFoundException::new);

        ArticleStatus status = article.getStatus();

        boolean isPublished = status == ArticleStatus.PUBLISHED;
        boolean isOwner = article.getAuthorAccountId() == accountId;

        if (role.equals("ADMIN")
                || isPublished
                || (role.equals("AUTHOR") && isOwner)
                || (role.equals("EDITOR") && status == ArticleStatus.PENDING_REVIEW)) {
            Map<Long, UserProfileInfoDto> userProfiles = userProfileClient
                    .getUserProfileInfo(Set.of(article.getAuthorAccountId()));
            return new GetArticlesResponse(article.getId(),
                    article.getTitle(),
                    article.getContent(),
                    article.getCoverObjectKey(),
                    Collections.singletonMap(article.getAuthorAccountId(),
                            userProfiles.get(article.getAuthorAccountId())),
                    article.getStatus(),
                    article.getCreatedAt(),
                    article.getPublishedAt(),
                    article.getRejectionReason());
        }

        throw new AccessDeniedException("Not enough rights to view this article");

    }

    @Transactional
    @CacheEvict(cacheNames = "publishedArticles", allEntries = true)
    public Article add(CreateArticleRequest requestBody, Long accountId) {
        Article saved = repository.save(new Article(requestBody.title(), requestBody.content(), accountId, ArticleStatus.DRAFT));
        publishPredictionChanged(saved.getId());
        return saved;
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "publishedArticles", allEntries = true),
            @CacheEvict(cacheNames = "articleById", key = "#id")
    })
    public Article updateById(UpdateArticleRequest request, long id, long accountId, String role) {
        Article response = repository.findByIdForUpdate(id).orElseThrow(ArticleNotFoundException::new);
        if (response.getStatus().name().equals("PUBLISHED") || response.getStatus().name().equals("ARCHIVED"))
            throw new IncorrectArticleStatusException();
        checkIfEditable(response, accountId, role);
        checkIfAccessible(response, accountId, role);

        response.setTitle(request.title());
        response.setContent(request.content());
        response.setUpdatedAt(Instant.now());
        publishPredictionChanged(response.getId());

        return response;
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "publishedArticles", allEntries = true),
            @CacheEvict(cacheNames = "articleById", key = "#id")
    })
    public void delete(long id, long accountId, String role) {
        Article response = repository.findById(id).orElseThrow(ArticleNotFoundException::new);
        checkIfEditable(response, accountId, role);
        checkIfAccessible(response, accountId, role);

        repository.deleteById(id);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "publishedArticles", allEntries = true),
            @CacheEvict(cacheNames = "articleById", key = "#id")
    })
    public Article patchById(PatchArticleRequest request, long id, long accountId, String role) {
        Article response = repository.findById(id).orElseThrow(ArticleNotFoundException::new);
        String status = response.getStatus().name();

        if (status.equals("PUBLISHED") || status.equals("ARCHIVED"))
            throw new IncorrectArticleStatusException();
        checkIfEditable(response, accountId, role);
        checkIfAccessible(response, accountId, role);
        if (request.title() != null)
            response.setTitle(request.title());
        if (request.content() != null)
            response.setContent(request.content());

        response.setUpdatedAt(Instant.now());
        publishPredictionChanged(response.getId());
        return response;
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "publishedArticles", allEntries = true),
            @CacheEvict(cacheNames = "articleById", key = "#articleId")
    })
    public void submitForReview(long articleId, long accountId) {
        Article foundArticle = repository.findByIdForUpdate(articleId).orElseThrow(ArticleNotFoundException::new);

        String status = foundArticle.getStatus().name();

        if (foundArticle.getAuthorAccountId() != accountId)
            throw new AccessDeniedException("You can't perform this operation");
        if (!status.equals("DRAFT") && !status.equals("REJECTED") && !status.equals("ARCHIVED"))
            throw new IncorrectArticleStatusException();

        foundArticle.setStatus(ArticleStatus.valueOf("PENDING_REVIEW"));
        foundArticle.setRejectionReason("");
        foundArticle.setModeratedAt(null);
        publishPredictionChanged(foundArticle.getId());
    }

    @Transactional(readOnly = true)
    public Page<Article> getPendingArticles(Pageable request) {
        return repository.findAllByStatus(ArticleStatus.PENDING_REVIEW, request);
    }

    @Transactional(readOnly = true)
    public Page<EditorPendingArticleResponse> getPendingArticlesWithPredictions(int page, int size, String sortBy) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Object[]> rows;
        if (sortBy == null || sortBy.isBlank()) {
            rows = repository.findPendingWithPredictionsDefault(pageable);
        } else if ("risk".equalsIgnoreCase(sortBy)) {
            rows = repository.findPendingWithPredictionsOrderByRisk(pageable);
        } else if ("engagement".equalsIgnoreCase(sortBy)) {
            rows = repository.findPendingWithPredictionsOrderByEngagement(pageable);
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported sortBy value: " + sortBy);
        }

        List<Long> articleIds = rows.getContent().stream()
                .map(row -> ((Article) row[0]).getId())
                .toList();

        Map<Long, Integer> imageCounts = new HashMap<>();
        if (!articleIds.isEmpty()) {
            for (Object[] countRow : imageRepository.countByArticleIds(articleIds)) {
                imageCounts.put(((Number) countRow[0]).longValue(), ((Number) countRow[1]).intValue());
            }
        }

        return rows.map(row -> {
            Article article = (Article) row[0];
            ArticlePrediction prediction = (ArticlePrediction) row[1];
            int imagesCount = imageCounts.getOrDefault(article.getId(), 0);

            if (prediction == null) {
                return new EditorPendingArticleResponse(
                        article.getId(),
                        article.getTitle(),
                        article.getContent(),
                        article.getAuthorAccountId(),
                        article.getStatus(),
                        article.getCreatedAt(),
                        article.getUpdatedAt(),
                        article.getCoverObjectKey(),
                        null,
                        null,
                        null,
                        null,
                        "PENDING",
                        true,
                        null,
                        null
                );
            }

            String expectedFingerprint = ArticlePredictionService.computeFingerprint(article, imagesCount);
            boolean stale = !prediction.getInputFingerprint().equals(expectedFingerprint);
            double riskScore = 1.0 - prediction.getApprovalProbability();

            return new EditorPendingArticleResponse(
                    article.getId(),
                    article.getTitle(),
                    article.getContent(),
                    article.getAuthorAccountId(),
                    article.getStatus(),
                    article.getCreatedAt(),
                    article.getUpdatedAt(),
                    article.getCoverObjectKey(),
                    prediction.getApprovalProbability(),
                    riskScore,
                    prediction.getPredictedEngagementLevel(),
                    prediction.getPredictedEngagementScore(),
                    stale ? "STALE" : "READY",
                    stale,
                    prediction.getModelVersion(),
                    prediction.getCalculatedAt()
            );
        });
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "publishedArticles", allEntries = true),
            @CacheEvict(cacheNames = "articleById", key = "#articleId")
    })
    public void moderateArticle(long articleId, ModerationDecision decision, String rejectionReason) {
        Article foundArticle = repository.findByIdForUpdate(articleId).orElseThrow(ArticleNotFoundException::new);

        if (!foundArticle.getStatus().name().equals("PENDING_REVIEW"))
            throw new IncorrectArticleStatusException();

        switch (decision) {
            case APPROVED -> {
                foundArticle.setStatus(ArticleStatus.valueOf("PUBLISHED"));
                foundArticle.setPublishedAt(Instant.now());
                foundArticle.setModeratedAt(Instant.now());
                foundArticle.setRejectionReason("");
            }

            case REJECTED -> {
                foundArticle.setStatus(ArticleStatus.valueOf("REJECTED"));
                foundArticle.setModeratedAt(Instant.now());
                foundArticle.setRejectionReason(rejectionReason);
            }
        }
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "publishedArticles", allEntries = true),
            @CacheEvict(cacheNames = "articleById", key = "#articleId")
    })
    public void archiveArticle(long articleId, long accountId, String role) {
        Article foundArticle = repository.findByIdForUpdate(articleId).orElseThrow(ArticleNotFoundException::new);

        if (!foundArticle.getStatus().name().equals("PUBLISHED"))
            throw new IncorrectArticleStatusException();
        checkIfAccessible(foundArticle, accountId, role);

        foundArticle.setStatus(ArticleStatus.ARCHIVED);

    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "publishedArticles", allEntries = true),
            @CacheEvict(cacheNames = "articleById", key = "#articleId")
    })
    public void withdrawReview(long articleId, long accountId, String role) {
        Article foundArticle = repository.findByIdForUpdate(articleId).orElseThrow(ArticleNotFoundException::new);

        boolean isAuthor = foundArticle.getAuthorAccountId() == accountId;
        boolean isAdminOrEditor = role.equals("ADMIN") || role.equals("EDITOR");

        if (!isAdminOrEditor && !isAuthor) {
            throw new AccessDeniedException("You do not have permission to withdraw this article");
        }

        if (foundArticle.getStatus() != ArticleStatus.PENDING_REVIEW) {
            throw new IncorrectArticleStatusException("Article is not in PENDING_REVIEW status");
        }

        foundArticle.setStatus(ArticleStatus.DRAFT);
    }
}
