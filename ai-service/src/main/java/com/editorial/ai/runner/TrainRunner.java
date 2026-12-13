package com.editorial.ai.runner;

import com.editorial.ai.configuration.TrainingConfig;
import com.editorial.ai.service.training.ArticleTrainingService;
import com.editorial.ai.service.training.TrainingReport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("train")
@RequiredArgsConstructor
@Slf4j
public class TrainRunner implements CommandLineRunner {

    private final TrainingConfig trainingConfig;
    private final ArticleTrainingService articleTrainingService;

    @Override
    public void run(String... args) {
        TrainingReport report = articleTrainingService.trainFromFiles(trainingConfig);
        log.info("TrainRunner completed: bestEpoch={}, bestValLoss={}",
                report.bestEpoch(), report.bestValidationLoss());
    }
}