package com.editorial.article.controller;

import com.editorial.article.dto.article.RejectReasonRequest;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.enums.ModerationDecision;
import com.editorial.article.service.ArticleService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/editor/articles")
public class ArticleEditorController {
    private final ArticleService service;

    public ArticleEditorController(ArticleService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<Page<Article>> getPending(@Min(0) @RequestParam(name="page", defaultValue = "0") int page,
                                                    @Min(1) @Max(100) @RequestParam(name="size", defaultValue = "20") int size) {
        return ResponseEntity.ok(service.getPendingArticles(PageRequest.of(page, size, Sort.by("createdAt").ascending().and(Sort.by("id").ascending()))));
    }

    @PostMapping("/{id}/moderate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void moderate(@PathVariable long id,
                         @RequestParam ModerationDecision decision,
                         @RequestBody(required = false) RejectReasonRequest request) {
        service.moderateArticle(id, decision, request != null ? request.rejectionReason() : null);
    }

}
