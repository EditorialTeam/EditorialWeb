package com.editorial.auth.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class ClientConfig {
    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    @Bean
    public RestClient mailServiceClient(RestClient.Builder builder) {
        return builder.baseUrl("http://mail-service:8080").build();
    }
}
