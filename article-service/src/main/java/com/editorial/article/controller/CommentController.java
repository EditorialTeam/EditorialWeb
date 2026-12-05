package com.editorial.article.controller;

import com.editorial.article.dto.comment.GetCommentsResponse;
import com.editorial.article.dto.comment.PatchComment;
import com.editorial.article.dto.comment.PostCommentRequest;
import com.editorial.article.service.article.ArticleService;
import com.editorial.article.service.comment.CommentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/articles")
public class CommentController {
    private final CommentService service;
    private final ArticleService articleService;

    public CommentController(CommentService service, ArticleService articleService) {
        this.service = service;
        this.articleService = articleService;
    }

    @PostMapping("/{articleId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public GetCommentsResponse postComment(@PathVariable long articleId,
                            @Valid @RequestBody PostCommentRequest request,
                            @AuthenticationPrincipal Jwt jwt) {
        return service.postComment(request, articleId, Long.parseLong(jwt.getSubject()));
    }

    @GetMapping("/{articleId}/comments")
    @ResponseStatus(HttpStatus.OK)
    public Page<GetCommentsResponse> getRootComments(@Min(0) @RequestParam(defaultValue = "0", name="page") int page,
                                                     @Min(1) @Max(100) @RequestParam(defaultValue = "20", name="size") int size,
                                                     @PathVariable long articleId,
                                                     @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            articleService.findById(articleId, "GUEST", 0L);
        }
        return service.getRootComments(articleId, PageRequest.of(page, size, Sort.by("createdAt").descending().and(Sort.by("id").ascending())));
    }

    @GetMapping("/{articleId}/comments/{rootCommentId}/replies")
    @ResponseStatus(HttpStatus.OK)
    public Page<GetCommentsResponse> getReplies(@Min(0) @RequestParam(defaultValue = "0", name="page") int page,
                                                @Min(1) @Max(100) @RequestParam(defaultValue = "20", name="size") int size,
                                                @PathVariable long articleId,
                                                @PathVariable long rootCommentId,
                                                @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            articleService.findById(articleId, "GUEST", 0L);
        }
        return service.getReplies(articleId, rootCommentId,
                PageRequest.of(page, size,
                        Sort.by("createdAt").descending().and(Sort.by("id").ascending())));
    }

    @PatchMapping("/{articleId}/comments/{commentId}")
    public ResponseEntity<PatchComment> editComment(@PathVariable long articleId,
                                                    @PathVariable long commentId,
                                                    @RequestBody PatchComment request,
                                                    @AuthenticationPrincipal Jwt jwt) {

        return ResponseEntity.ok(service.editComment(articleId, commentId, Long.parseLong(jwt.getSubject()), jwt.getClaimAsString("role"), request));
    }

    @DeleteMapping("/{articleId}/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@PathVariable long articleId,
                              @PathVariable long commentId,
                              @AuthenticationPrincipal Jwt jwt) {
        service.deleteComment(articleId, commentId, Long.parseLong(jwt.getSubject()) ,jwt.getClaimAsString("role"));
    }
}
