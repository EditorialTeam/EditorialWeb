package com.editorial.ai.controller;

import com.editorial.ai.dto.ArticlePredictionRequest;
import com.editorial.ai.dto.ArticlePredictionResponse;
import com.editorial.ai.dto.ModelStatusResponse;
import com.editorial.ai.exception.GlobalExceptionHandler;
import com.editorial.ai.exception.InvalidPredictionRequestException;
import com.editorial.ai.exception.ModelNotReadyException;
import com.editorial.ai.model.enums.EngagementLevel;
import com.editorial.ai.service.prediction.ArticlePredictionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PredictionControllerTest {

    private ArticlePredictionService predictionService;
    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        predictionService = mock(ArticlePredictionService.class);
        objectMapper = JsonMapper.builder().build();
        mockMvc = MockMvcBuilders
                .standaloneSetup(new PredictionController(predictionService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void predictArticleReturns200() throws Exception {
        when(predictionService.predict(any())).thenReturn(new ArticlePredictionResponse(
                0.82,
                true,
                EngagementLevel.HIGH,
                102.5,
                Map.of(EngagementLevel.LOW, 0.05, EngagementLevel.MEDIUM, 0.15, EngagementLevel.HIGH, 0.80),
                "editorial-multitask",
                "2"
        ));

        String body = objectMapper.writeValueAsString(new ArticlePredictionRequest(
                "Заголовок", "Текст статьи", true, 2, 0.75, false));

        mockMvc.perform(post("/api/v1/predictions/article")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalProbability").value(0.82))
                .andExpect(jsonPath("$.recommendedApproved").value(true))
                .andExpect(jsonPath("$.predictedEngagement").value("HIGH"))
                .andExpect(jsonPath("$.predictedEngagementScore").value(102.5))
                .andExpect(jsonPath("$.modelEpoch").value("2"));
    }

    @Test
    void predictArticleReturns400OnInvalidInput() throws Exception {
        when(predictionService.predict(any()))
                .thenThrow(new InvalidPredictionRequestException("At least one of title or content must not be blank"));

        mockMvc.perform(post("/api/v1/predictions/article")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"content\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void predictArticleReturns503WhenModelNotReady() throws Exception {
        when(predictionService.predict(any()))
                .thenThrow(new ModelNotReadyException("Model not loaded"));

        mockMvc.perform(post("/api/v1/predictions/article")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Тест\",\"content\":\"Текст\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void statusReturnsModelInfo() throws Exception {
        when(predictionService.getStatus()).thenReturn(
                new ModelStatusResponse(true, "editorial-multitask", "2", 20000, 256, "Ready"));

        mockMvc.perform(get("/api/v1/predictions/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(true))
                .andExpect(jsonPath("$.vocabSize").value(20000));
    }
}