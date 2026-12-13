package com.editorial.article.client;

import com.editorial.article.dto.client.AiPredictionRequest;
import com.editorial.article.dto.client.AiPredictionResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

@Component
@Slf4j
public class RestAiServiceClient {

    private final RestClient restClient;

    public RestAiServiceClient(@Qualifier("aiServiceRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public Optional<AiPredictionResponse> predictArticle(AiPredictionRequest request) {
        try {
            AiPredictionResponse response = restClient
                    .post()
                    .uri("/api/v1/predictions/article")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(AiPredictionResponse.class);
            return Optional.ofNullable(response);
        } catch (RestClientException e) {
            log.warn("AI service prediction request failed: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
