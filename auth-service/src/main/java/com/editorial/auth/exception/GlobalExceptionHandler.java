package com.editorial.auth.exception;

import com.editorial.auth.dto.error.ApiError;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(AccountAlreadyExistsException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ApiError handleAccountAlreadyExistsError(AccountAlreadyExistsException e) {
        return new ApiError("CONFLICT", "User Already exists", null); //tbd
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError handleInvalidCredentials(InvalidCredentialsException e) {
        return new ApiError("INVALID_CREDENTIALS", "Invalid email or password", null);
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ApiError handleRefreshTokenExpired(InvalidRefreshTokenException e) {
        return new ApiError("INVALID_REFRESH_TOKEN", "Refresh token is invalid, need to re-login", null);
    }

    @ExceptionHandler(AccountStillPendingException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ApiError handleAccountStillPending(AccountStillPendingException e) {
        return new ApiError("ACCOUNT_STILL_PENDING", "Couldn't log you in because user profile hasn't been created yet", null);
    }

    @ExceptionHandler(AccountNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiError handleAccountNotFound(AccountNotFoundException e) {
        return new ApiError("ACCOUNT_NOT_FOUND", "Couldn't find such account", null);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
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

    @ExceptionHandler(AccountBannedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ApiError handleAccountBanned(AccountBannedException e) {
        return new ApiError("BANNED_ACCOUNT", "This account has been banned for an undisclosed reason", null);
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ApiError handleIllegalState(IllegalStateException e) {
        return new ApiError("INVALID_ACCOUNT_STATUS", "Account status does not allow this operation", null);
    }

    @ExceptionHandler(EmailCodeNotSentException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ApiError handleCodeNotSent() {
        return new ApiError("CODE_NOT_SENT", "We couldn't send the code to your e-mail", null);
    }

    @ExceptionHandler(InvalidEmailCodeException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError handleInvalidCodeInput() {
        return new ApiError("INVALID_CODE", "This code is invalid, please try again", null);
    }

    @ExceptionHandler(NotEnoughAttempsException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError handleNotEnoughAttempts() {
        return new ApiError("CODE_NOT_SENT", "Please try again", null);
    }

    @ExceptionHandler(VerificationCodeExpiredException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ApiError handleVerificationCodeExpired() {
        return new ApiError("CODE_EXPIRED", "This code has expired, please resend",  null);
    }

    @ExceptionHandler(AccountTimedOutException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ApiError handleTimeOut() {
        return new ApiError("TIMED_OUT", "Please try again later", null);
    }
}
