package com.editorial.article.service.comment;

import com.editorial.article.client.UserProfileClient;
import com.editorial.article.dto.client.UserProfileInfoDto;
import com.editorial.article.dto.comment.GetCommentsResponse;
import com.editorial.article.dto.comment.PatchComment;
import com.editorial.article.dto.comment.PostCommentRequest;
import com.editorial.article.exception.ArticleNotFoundException;
import com.editorial.article.exception.CommentNotAccessibleException;
import com.editorial.article.exception.CommentNotFoundException;
import com.editorial.article.exception.IncorrectArticleStatusException;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.entity.Comment;
import com.editorial.article.model.enums.ArticleStatus;
import com.editorial.article.repository.ArticleRepository;
import com.editorial.article.repository.CommentRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class CommentService {
    private final CommentRepository commentRepository;
    private final ArticleRepository articleRepository;
    private final UserProfileClient client;


    public CommentService(CommentRepository commentRepository,
                          ArticleRepository articleRepository,
                          UserProfileClient client) {
        this.commentRepository = commentRepository;
        this.articleRepository = articleRepository;
        this.client = client;
    }

    public Page<GetCommentsResponse> getCommentsResponses(Page<Comment> response, boolean isRoot) {
        Map<Long, UserProfileInfoDto> userProfiles = client.getUserProfileInfo(response.getContent()
                .stream()
                .map(Comment::getAuthorAccountId).collect(Collectors.toSet()));

        if (!isRoot) {
            return response.map(
                    comment ->
                            new GetCommentsResponse(
                                    comment.getId(),
                                    comment.getArticle().getId(),
                                    comment.getParentComment().getId(),
                                    comment.getAuthorAccountId(),
                                    userProfiles.get(comment.getAuthorAccountId()) == null ? null : userProfiles.get(comment.getAuthorAccountId()).displayName(),
                                    comment.getContent(),
                                    comment.getCreatedAt(),
                                    comment.getUpdatedAt(),
                                    comment.isDeleted()
                            )
            );
        }
        else {
            return response.map(
                    comment ->
                            new GetCommentsResponse(
                                    comment.getId(),
                                    comment.getArticle().getId(),
                                    null,
                                    comment.getAuthorAccountId(),
                                    userProfiles.get(comment.getAuthorAccountId()) == null ? null : userProfiles.get(comment.getAuthorAccountId()).displayName(),
                                    comment.getContent(),
                                    comment.getCreatedAt(),
                                    comment.getUpdatedAt(),
                                    comment.isDeleted()
                            )
            );
        }
    }


    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "articleComments", allEntries = true),
            @CacheEvict(cacheNames = "commentReplies", allEntries = true)
    })
    public GetCommentsResponse postComment(PostCommentRequest request, long articleId, long authorAccountId) {
        Article foundArticle = articleRepository.findById(articleId).orElseThrow(ArticleNotFoundException::new);

        Long parentId = request.parentId();
        String content = request.content();

        if (foundArticle.getStatus() != ArticleStatus.PUBLISHED) throw new IncorrectArticleStatusException();

        Comment parentComment = null;

        if (parentId != null) {
            parentComment = commentRepository.findById(parentId).orElseThrow(CommentNotFoundException::new);
            if (parentComment.getArticle().getId() != articleId) throw new AccessDeniedException("Can't post comment here");
            if (parentComment.isDeleted()) throw new IllegalStateException();
        }

        Comment saved = commentRepository.save(new Comment(foundArticle,
                parentComment,
                authorAccountId,
                content));

        return new GetCommentsResponse(
                saved.getId(),
                saved.getArticle().getId(),
                parentComment == null ? null : saved.getParentComment().getId(),
                saved.getAuthorAccountId(),
                "",
                saved.getContent(),
                saved.getCreatedAt(),
                saved.getUpdatedAt(),
                saved.isDeleted()
        );
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "articleComments", key = "{#articleId, #request.pageNumber, #request.pageSize, #request.sort.toString()}")
    public Page<GetCommentsResponse> getRootComments(long articleId, Pageable request) {
        Page<Comment> response = commentRepository.findAllByArticleIdAndParentCommentIsNull(articleId, request);

        return getCommentsResponses(response, true);
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "commentReplies", key = "{#articleId, #parentId, #request.pageNumber, #request.pageSize, #request.sort.toString()}")
    public Page<GetCommentsResponse> getReplies(long articleId, long parentId, Pageable request) {
        Page<Comment> response = commentRepository.findAllByArticleIdAndParentCommentId(articleId, parentId, request);
        return getCommentsResponses(response, false);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "articleComments", allEntries = true),
            @CacheEvict(cacheNames = "commentReplies", allEntries = true)
    })
    public PatchComment editComment(long articleId, long commentId, long authorId, String role, PatchComment request) {
        Article foundArticle = articleRepository.findById(articleId).orElseThrow(ArticleNotFoundException::new);
        Comment foundComment = commentRepository.findById(commentId).orElseThrow(CommentNotFoundException::new);

        if ((foundComment.getArticle().getId() != foundArticle.getId()) || foundComment.isDeleted()) throw new CommentNotAccessibleException();

        if (foundComment.getAuthorAccountId() == authorId && request.content() != null) {
            foundComment.setContent(request.content());
            foundComment.setUpdatedAt(Instant.now());
        } else {
            throw new AccessDeniedException("Not enough rights to edit this.");
        }

        return new PatchComment(foundComment.getContent());
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "articleComments", allEntries = true),
            @CacheEvict(cacheNames = "commentReplies", allEntries = true)
    })
    public void deleteComment(long articleId, long commentId, long authorId, String role) {
        Article foundArticle = articleRepository.findById(articleId).orElseThrow(ArticleNotFoundException::new);
        Comment foundComment = commentRepository.findById(commentId).orElseThrow(CommentNotFoundException::new);

        if ((foundComment.getArticle().getId() != foundArticle.getId()) || foundComment.isDeleted())
            throw new CommentNotAccessibleException();

        if (((role.equals("AUTHOR") && foundArticle.getAuthorAccountId() == authorId)) || role.equals("ADMIN")
                || ((role.equals("USER") || role.equals("EDITOR")) && foundComment.getAuthorAccountId() == authorId)) {
            foundComment.setContent("This comment was deleted :(");
            foundComment.setDeleted(true);
        }
    }
}
