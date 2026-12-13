package com.editorial.ai.controller;

import com.editorial.ai.dto.ArticlePredictionRequest;
import com.editorial.ai.dto.ArticlePredictionResponse;
import com.editorial.ai.dto.ModelStatusResponse;
import com.editorial.ai.service.prediction.ArticlePredictionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/predictions")
@RequiredArgsConstructor
public class PredictionController {

    private final ArticlePredictionService predictionService;

    @PostMapping("/article")
    public ResponseEntity<ArticlePredictionResponse> predictArticle(
            @RequestBody ArticlePredictionRequest request
    ) {
        return ResponseEntity.ok(predictionService.predict(request));
    }

    @GetMapping("/status")
    public ResponseEntity<ModelStatusResponse> getStatus() {
        return ResponseEntity.ok(predictionService.getStatus());
    }
}