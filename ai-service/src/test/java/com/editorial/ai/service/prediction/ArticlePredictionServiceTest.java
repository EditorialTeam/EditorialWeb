package com.editorial.ai.service.prediction;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.configuration.TrainingConfig;
import com.editorial.ai.dto.ArticlePredictionRequest;
import com.editorial.ai.dto.ArticlePredictionResponse;
import com.editorial.ai.exception.InvalidPredictionRequestException;
import com.editorial.ai.exception.ModelNotReadyException;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import com.editorial.ai.service.training.ArticleFeatureExtractor;
import com.editorial.ai.service.training.ArticleTrainingService;
import com.editorial.ai.service.training.PreprocessingConfig;
import com.editorial.ai.service.training.TextPreprocessor;
import com.editorial.ai.service.training.TrainingEvaluator;
import com.editorial.ai.service.training.Vocabulary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticlePredictionServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void predictsOnTrainedCheckpointAndValidatesInputs() {
        ObjectMapper objectMapper = JsonMapper.builder().build();
        TextPreprocessor preprocessor = new TextPreprocessor();
        ArticleFeatureExtractor featureExtractor = new ArticleFeatureExtractor(preprocessor);

        List<DatasetSample> trainSamples = List.of(
                sample("1", "Архитектура Java Spring", "Подробный разбор архитектуры и тестов", 1, EngagementLevel.HIGH),
                sample("2", "Короткий черновик", "Мало текста", 0, EngagementLevel.LOW),
                sample("3", "Оптимизация SQL запросов", "Индексы и планы выполнения в PostgreSQL", 1, EngagementLevel.MEDIUM),
                sample("4", "Тестовая заметка", "Пустой набросок без деталей", 0, EngagementLevel.LOW)
        );
        List<DatasetSample> valSamples = List.of(trainSamples.get(0), trainSamples.get(1));

        Vocabulary vocabulary = Vocabulary.build(trainSamples, preprocessor, 1, 200);
        PipelineConfig pipelineConfig = new PipelineConfig();
        pipelineConfig.getAuthorHistory().setDefaultNewAuthorApprovalRate(0.5);
        PreprocessingConfig preprocessingConfig = featureExtractor.fitConfig(trainSamples, pipelineConfig);

        Path artifactsDir = tempDir.resolve("artifacts");
        Path modelDir = artifactsDir.resolve("model");
        vocabulary.save(artifactsDir.resolve("vocab.json"), objectMapper);
        preprocessingConfig.save(artifactsDir.resolve("config.json"), objectMapper);

        TrainingConfig config = new TrainingConfig();
        config.setSeed(42L);
        config.setBatchSize(2);
        config.setLearningRate(0.005f);
        config.setMaxEpochs(2);
        config.setEarlyStoppingPatience(2);
        config.setArtifactsDir(artifactsDir.toString());
        config.setModelDir(modelDir.toString());
        config.setModelName("editorial-test");

        ArticleTrainingService trainingService = new ArticleTrainingService(
                preprocessor, featureExtractor, new TrainingEvaluator(), objectMapper);
        trainingService.train(trainSamples, valSamples, List.of(), vocabulary, preprocessingConfig, config);

        ArticlePredictionService predictionService = new ArticlePredictionService(
                preprocessor, featureExtractor, config, objectMapper, new MockEnvironment());
        try {
            ArticlePredictionResponse response = predictionService.predict(new ArticlePredictionRequest(
                    "Разбор JVM и Spring Boot",
                    "Практический гайд по настройке микросервиса.",
                    null, null, null, null
            ));

            assertTrue(response.approvalProbability() >= 0.0 && response.approvalProbability() <= 1.0);
            assertNotNull(response.predictedEngagement());
            assertEquals(3, response.engagementProbabilities().size());
            double probSum = response.engagementProbabilities().values().stream()
                    .mapToDouble(Double::doubleValue)
                    .sum();
            assertEquals(1.0, probSum, 1e-5);
            assertEquals("editorial-test", response.modelName());
            assertNotNull(response.modelEpoch());
            assertTrue(predictionService.getStatus().ready());

            assertThrows(InvalidPredictionRequestException.class, () ->
                    predictionService.predict(new ArticlePredictionRequest("  ", "", null, null, null, null)));
            assertThrows(InvalidPredictionRequestException.class, () ->
                    predictionService.predict(new ArticlePredictionRequest("Title", "Text", true, -1, 0.5, false)));
            assertThrows(InvalidPredictionRequestException.class, () ->
                    predictionService.predict(new ArticlePredictionRequest("Title", "Text", true, 0, 1.5, false)));
        } finally {
            predictionService.shutdown();
        }
    }

    @Test
    void throwsModelNotReadyWhenArtifactsMissing() {
        ObjectMapper objectMapper = JsonMapper.builder().build();
        TextPreprocessor preprocessor = new TextPreprocessor();
        ArticleFeatureExtractor featureExtractor = new ArticleFeatureExtractor(preprocessor);

        TrainingConfig config = new TrainingConfig();
        config.setArtifactsDir(tempDir.resolve("missing-artifacts").toString());
        config.setModelDir(tempDir.resolve("missing-model").toString());

        ArticlePredictionService predictionService = new ArticlePredictionService(
                preprocessor, featureExtractor, config, objectMapper, new MockEnvironment());

        assertThrows(ModelNotReadyException.class, () ->
                predictionService.predict(new ArticlePredictionRequest("Title", "Body", true, 1, 0.5, false)));
    }

    private static DatasetSample sample(
            String id, String title, String content, int approval, EngagementLevel level
    ) {
        return DatasetSample.builder()
                .id(id)
                .dataSourceType(DataSourceType.SYNTHETIC_DEMO)
                .synthetic(true)
                .title(title)
                .content(content)
                .hasCover(approval == 1)
                .imagesCount(approval)
                .authorApprovalRate(approval == 1 ? 0.9 : 0.2)
                .newAuthor(approval == 0)
                .approvalLabel(approval)
                .hasApprovalTarget(true)
                .engagementLevel(level)
                .hasEngagementTarget(true)
                .build();
    }
}