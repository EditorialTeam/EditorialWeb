package com.editorial.article.repository;

import com.editorial.article.model.entity.Article;
import com.editorial.article.model.entity.ArticlePrediction;
import com.editorial.article.model.enums.ArticleStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface ArticleRepository extends JpaRepository<Article, Long>, JpaSpecificationExecutor<Article> {
    Page<Article> findAllByStatus(ArticleStatus status, Pageable pageable);
    Page<Article> findAllByAuthorAccountId(long accountId, Pageable pageable);
    boolean existsById(long id);

    @Query("""
            SELECT a.status FROM Article a
            WHERE a.authorAccountId = :authorId
              AND a.status IN ('PUBLISHED', 'REJECTED')
              AND COALESCE(a.moderatedAt, a.publishedAt, a.updatedAt, a.createdAt) < :beforeCreatedAt
            """)
    List<ArticleStatus> findDecidedStatusesBefore(
            @Param("authorId") long authorId,
            @Param("beforeCreatedAt") Instant beforeCreatedAt
    );

    @Query(
            value = """
                    SELECT a, p FROM Article a
                    LEFT JOIN ArticlePrediction p ON p.articleId = a.id
                    WHERE a.status = 'PENDING_REVIEW'
                    ORDER BY a.createdAt ASC, a.id ASC
                    """,
            countQuery = "SELECT COUNT(a) FROM Article a WHERE a.status = 'PENDING_REVIEW'"
    )
    Page<Object[]> findPendingWithPredictionsDefault(Pageable pageable);

    @Query(
            value = """
                    SELECT a, p FROM Article a
                    LEFT JOIN ArticlePrediction p ON p.articleId = a.id
                    WHERE a.status = 'PENDING_REVIEW'
                    ORDER BY CASE WHEN p.approvalProbability IS NULL THEN 1 ELSE 0 END ASC,
                             (1.0 - p.approvalProbability) DESC,
                             a.createdAt ASC,
                             a.id ASC
                    """,
            countQuery = "SELECT COUNT(a) FROM Article a WHERE a.status = 'PENDING_REVIEW'"
    )
    Page<Object[]> findPendingWithPredictionsOrderByRisk(Pageable pageable);

    @Query(
            value = """
                    SELECT a, p FROM Article a
                    LEFT JOIN ArticlePrediction p ON p.articleId = a.id
                    WHERE a.status = 'PENDING_REVIEW'
                    ORDER BY CASE WHEN p.predictedEngagementScore IS NULL THEN 1 ELSE 0 END ASC,
                             p.predictedEngagementScore DESC,
                             a.createdAt ASC,
                             a.id ASC
                    """,
            countQuery = "SELECT COUNT(a) FROM Article a WHERE a.status = 'PENDING_REVIEW'"
    )
    Page<Object[]> findPendingWithPredictionsOrderByEngagement(Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Article a WHERE a.id = :id")
    Optional<Article> findByIdForUpdate(@Param("id") long id);
}
