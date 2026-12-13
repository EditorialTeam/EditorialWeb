package com.editorial.article.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class ClientConfig {
    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    @Bean
    public RestClient userServiceRestClient(RestClient.Builder builder) {
        return builder.baseUrl("http://user-service:8080").build();
    }

    @Bean
    public RestClient fileServiceRestClient(RestClient.Builder builder) {
        return builder.baseUrl("http://file-service:8080").build();
    }

    @Bean
    public RestClient aiServiceRestClient(
            RestClient.Builder builder,
            @Value("${ai.service.url:http://ai-service:8085}") String aiServiceUrl
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return builder
                .baseUrl(aiServiceUrl)
                .requestFactory(requestFactory)
                .build();
    }
}
