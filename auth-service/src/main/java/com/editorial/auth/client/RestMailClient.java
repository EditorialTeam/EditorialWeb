package com.editorial.auth.client;

import com.editorial.auth.dto.auth.SendVerificationCodeRequest;
import com.editorial.auth.exception.EmailCodeNotSentException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@Slf4j
public class RestMailClient {
    private final RestClient client;

    public RestMailClient(RestClient client) {
        this.client = client;
    }


    public void sendCode(SendVerificationCodeRequest request) {
        try {
            client.post()
                    .uri("/api/internal/mail/verification")
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch(RestClientException e) {
            log.warn("Mail service is unavailable");
            throw new EmailCodeNotSentException();
        }
    }
}
