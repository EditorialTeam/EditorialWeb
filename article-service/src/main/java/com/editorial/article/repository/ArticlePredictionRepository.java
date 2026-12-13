package com.editorial.article.repository;

import com.editorial.article.model.entity.ArticlePrediction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ArticlePredictionRepository extends JpaRepository<ArticlePrediction, Long> {
}
