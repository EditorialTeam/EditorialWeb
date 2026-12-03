package com.editorial.article.exception;

import com.editorial.article.dto.error.ApiError;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiError handleValidationError(MethodArgumentNotValidException e) {
        String code = "Validation error";
        String message = "Request validation failed";
        Map<String, String> errors = new HashMap<>();
        for (FieldError error : e.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(
                    error.getField(),
                    error.getDefaultMessage()
            );
        }

        return new ApiError(code, message, errors);
    }
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiError handleFaultyJsonError(HttpMessageNotReadableException e) {
        String code = "INVALID_JSON";
        String message = "Request body contains invalid JSON";
        Map<String, String> errors = Map.of();

        return new ApiError(code, message, errors);
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler({ArticleNotFoundException.class, ArticleImageNotFoundException.class, CommentNotFoundException.class, ReactionNotFoundException.class})
    public ApiError handleNotFoundArticle(Exception e) {
        String code = "NOT_FOUND";
        String message = "Couldn't find an element with such ID";
        Map<String, String> errors = Map.of();

        return new ApiError(code, message, errors);
    }

    @ResponseStatus(HttpStatus.FORBIDDEN)
    @ExceptionHandler(AccessDeniedException.class)
    public ApiError handleNotProperRights(AccessDeniedException e) {
        String code = "NOT_ENOUGH_RIGHTS";
        String message = "Not enough rights to edit this article";

        return new ApiError(code, message, null);
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(IncorrectArticleStatusException.class)
    public ApiError handleIncorrectStatus(IncorrectArticleStatusException e) {
        String code = "INCORRECT_ARTICLE_STATUS";
        String message = "Operation is not allowed for the current article status";

        return new ApiError(code, message, null);
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(InvalidFileRequestException.class)
    public ApiError handleInvalidFileRequest(InvalidFileRequestException e) {
        return new ApiError("INVALID_FILE_REQUEST", e.getMessage(), null);
    }

    @ResponseStatus(HttpStatus.BAD_GATEWAY)
    @ExceptionHandler(FileUploadException.class)
    public ApiError handleFileUploadError(FileUploadException e) {
        return new ApiError("FILE_UPLOAD_FAILED", "Couldn't upload file", null);
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CommentNotAccessibleException.class)
    public ApiError handleNonAccessibleComment(CommentNotAccessibleException e) {
        String code = "ILLEGAL_COMMENT_STATE";
        String message = "Non accessible comment";

        return new ApiError(code, message, null);
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(UnknownReactionTypeException.class)
    public ApiError handleUnknownReactionType(UnknownReactionTypeException e) {
        String code = "UNKNOWN_REACTION";
        String message = "No such reaction";

        return new ApiError(code, message, null);
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ApiError handleMethodValidation(HandlerMethodValidationException e) {
        Map<String, String> errors = new HashMap<>();
        e.getParameterValidationResults().forEach(result -> {
            String paramName = result.getMethodParameter().getParameterName();
            String key = paramName != null ? paramName : "parameter";
            result.getResolvableErrors().forEach(err ->
                    errors.putIfAbsent(key, err.getDefaultMessage()));
        });
        return new ApiError("VALIDATION_ERROR", "Request parameter validation failed", errors);
    }


}
