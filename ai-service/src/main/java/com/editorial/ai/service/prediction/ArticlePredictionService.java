package com.editorial.ai.service.prediction;

import ai.djl.MalformedModelException;
import ai.djl.Model;
import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.training.ParameterStore;
import com.editorial.ai.configuration.TrainingConfig;
import com.editorial.ai.dto.ArticlePredictionRequest;
import com.editorial.ai.dto.ArticlePredictionResponse;
import com.editorial.ai.dto.ModelStatusResponse;
import com.editorial.ai.exception.InvalidPredictionRequestException;
import com.editorial.ai.exception.ModelNotReadyException;
import com.editorial.ai.model.enums.EngagementLevel;
import com.editorial.ai.service.training.ArticleFeatureExtractor;
import com.editorial.ai.service.training.MultiTaskArticleBlock;
import com.editorial.ai.service.training.PreprocessingConfig;
import com.editorial.ai.service.training.TextPreprocessor;
import com.editorial.ai.service.training.Vocabulary;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@Service
@RequiredArgsConstructor
@Slf4j
public class ArticlePredictionService {

    private static final double APPROVAL_THRESHOLD = 0.5;
    private static final int MAX_TITLE_LENGTH = 1_000;
    private static final int MAX_CONTENT_LENGTH = 100_000;
    private static final Set<String> OFFLINE_PROFILES = Set.of("export", "preprocess", "train");

    private final TextPreprocessor textPreprocessor;
    private final ArticleFeatureExtractor featureExtractor;
    private final TrainingConfig trainingConfig;
    private final ObjectMapper objectMapper;
    private final Environment environment;

    private final AtomicReference<LoadedArtifacts> loadedRef = new AtomicReference<>();

    private record LoadedArtifacts(
            Vocabulary vocabulary,
            PreprocessingConfig preprocessingConfig,
            Model model,
            String modelEpoch
    ) implements AutoCloseable {
        @Override
        public void close() {
            model.close();
        }
    }

    @PostConstruct
    void initOnStartup() {
        boolean isOffline = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(OFFLINE_PROFILES::contains);
        if (isOffline) {
            return;
        }
        try {
            loadArtifactsIfPresent();
        } catch (Exception e) {
            log.warn("Could not preload prediction model on startup: {}", e.getMessage());
        }
    }

    @PreDestroy
    void shutdown() {
        LoadedArtifacts previous = loadedRef.getAndSet(null);
        if (previous != null) {
            previous.close();
        }
    }

    public ArticlePredictionResponse predict(ArticlePredictionRequest request) {
        validateRequest(request);
        LoadedArtifacts artifacts = ensureLoaded();

        Vocabulary vocabulary = artifacts.vocabulary();
        PreprocessingConfig preprocessingConfig = artifacts.preprocessingConfig();
        PreprocessingConfig.DefaultsSpec defaults = preprocessingConfig.getDefaults();

        String title = request.title() != null ? request.title() : defaults.getTitle();
        String content = request.content() != null ? request.content() : defaults.getContent();
        boolean hasCover = request.hasCover() != null ? request.hasCover() : defaults.isHasCover();
        int imagesCount = request.imagesCount() != null ? request.imagesCount() : defaults.getImagesCount();
        double authorApprovalRate = request.authorApprovalRate() != null
                ? request.authorApprovalRate()
                : defaults.getAuthorApprovalRate();
        boolean newAuthor = request.newAuthor() != null ? request.newAuthor() : defaults.isNewAuthor();

        TextPreprocessor.TokenizedArticle tokenized = textPreprocessor.tokenizeArticle(title, content);
        Vocabulary.EncodedSequence encoded = vocabulary.encode(tokenized.combinedTokens());
        double[] rawFeatures = featureExtractor.extractRawFeatures(
                tokenized, hasCover, imagesCount, authorApprovalRate, newAuthor, defaults);
        float[] normFeatures = featureExtractor.transform(rawFeatures, preprocessingConfig);

        int seqLen = vocabulary.getMaxLen();
        int metaDim = preprocessingConfig.getFeatureOrder().size();

        float approvalLogit;
        float[] engagementLogits;

        synchronized (artifacts.model()) {
            try (NDManager subManager = artifacts.model().getNDManager().newSubManager()) {
                NDArray tokenIds = subManager.create(encoded.tokenIds()).reshape(1, seqLen);
                NDArray attentionMask = subManager.create(encoded.attentionMask()).reshape(1, seqLen);
                NDArray metaFeatures = subManager.create(normFeatures).reshape(1, metaDim);

                ParameterStore parameterStore = new ParameterStore(subManager, false);
                NDList outputs = artifacts.model().getBlock().forward(
                        parameterStore,
                        new NDList(tokenIds, attentionMask, metaFeatures),
                        false
                );

                approvalLogit = outputs.get(0).toFloatArray()[0];
                engagementLogits = outputs.get(1).toFloatArray();
            }
        }

        double approvalProbability = sigmoid(approvalLogit);
        boolean recommendedApproved = approvalProbability >= APPROVAL_THRESHOLD;

        double[] engProbs = softmax3(engagementLogits);
        Map<EngagementLevel, Double> engagementProbabilities = new EnumMap<>(EngagementLevel.class);
        engagementProbabilities.put(EngagementLevel.LOW, engProbs[0]);
        engagementProbabilities.put(EngagementLevel.MEDIUM, engProbs[1]);
        engagementProbabilities.put(EngagementLevel.HIGH, engProbs[2]);

        EngagementLevel predictedEngagement = EngagementLevel.values()[argmax3(engProbs)];
        PreprocessingConfig.EngagementScoreSpec scoreSpec = preprocessingConfig.getEngagementScore() != null
                ? preprocessingConfig.getEngagementScore()
                : new PreprocessingConfig.EngagementScoreSpec();
        double predictedEngagementScore = engProbs[0] * scoreSpec.getLowRepresentative()
                + engProbs[1] * scoreSpec.getMediumRepresentative()
                + engProbs[2] * scoreSpec.getHighRepresentative();

        return new ArticlePredictionResponse(
                approvalProbability,
                recommendedApproved,
                predictedEngagement,
                predictedEngagementScore,
                engagementProbabilities,
                trainingConfig.getModelName(),
                artifacts.modelEpoch()
        );
    }

    public ModelStatusResponse getStatus() {
        LoadedArtifacts artifacts = loadedRef.get();
        if (artifacts == null) {
            return new ModelStatusResponse(
                    false,
                    trainingConfig.getModelName(),
                    null,
                    null,
                    null,
                    "Model is not loaded yet"
            );
        }
        return new ModelStatusResponse(
                true,
                trainingConfig.getModelName(),
                artifacts.modelEpoch(),
                artifacts.vocabulary().size(),
                artifacts.vocabulary().getMaxLen(),
                "Ready"
        );
    }

    private LoadedArtifacts ensureLoaded() {
        LoadedArtifacts current = loadedRef.get();
        if (current != null) {
            return current;
        }
        synchronized (this) {
            current = loadedRef.get();
            if (current != null) {
                return current;
            }
            if (!loadArtifactsIfPresent()) {
                throw new ModelNotReadyException(
                        "Model artifacts not found in artifactsDir=" + trainingConfig.getArtifactsDir()
                                + ", modelDir=" + trainingConfig.getModelDir());
            }
            return loadedRef.get();
        }
    }

    private synchronized boolean loadArtifactsIfPresent() {
        if (loadedRef.get() != null) {
            return true;
        }

        Path artifactsDir = Path.of(trainingConfig.getArtifactsDir());
        Path vocabPath = artifactsDir.resolve("vocab.json");
        Path configPath = artifactsDir.resolve("config.json");
        Path modelDir = Path.of(trainingConfig.getModelDir());

        if (!Files.exists(vocabPath) || !Files.exists(configPath) || !Files.isDirectory(modelDir)) {
            log.info("Prediction artifacts not present yet (vocab={}, config={}, modelDir={})",
                    Files.exists(vocabPath), Files.exists(configPath), Files.isDirectory(modelDir));
            return false;
        }

        Vocabulary vocabulary = Vocabulary.load(vocabPath, objectMapper);
        PreprocessingConfig preprocessingConfig = PreprocessingConfig.load(configPath, objectMapper);

        Model model = Model.newInstance(trainingConfig.getModelName());
        try {
            model.setBlock(new MultiTaskArticleBlock(vocabulary.size()));
            model.load(modelDir, trainingConfig.getModelName());
        } catch (IOException | MalformedModelException e) {
            model.close();
            throw new ModelNotReadyException("Failed to load trained model from " + modelDir, e);
        }

        String epoch = model.getProperty("Epoch");
        loadedRef.set(new LoadedArtifacts(vocabulary, preprocessingConfig, model, epoch));
        log.info("Loaded prediction model '{}' (epoch={}, vocabSize={}, maxSeqLen={})",
                trainingConfig.getModelName(), epoch, vocabulary.size(), vocabulary.getMaxLen());
        return true;
    }

    private static void validateRequest(ArticlePredictionRequest request) {
        if (request == null) {
            throw new InvalidPredictionRequestException("Request body must not be null");
        }
        boolean titleBlank = request.title() == null || request.title().isBlank();
        boolean contentBlank = request.content() == null || request.content().isBlank();
        if (titleBlank && contentBlank) {
            throw new InvalidPredictionRequestException("At least one of title or content must not be blank");
        }
        if (request.title() != null && request.title().length() > MAX_TITLE_LENGTH) {
            throw new InvalidPredictionRequestException("title length must be <= " + MAX_TITLE_LENGTH);
        }
        if (request.content() != null && request.content().length() > MAX_CONTENT_LENGTH) {
            throw new InvalidPredictionRequestException("content length must be <= " + MAX_CONTENT_LENGTH);
        }
        if (request.imagesCount() != null && request.imagesCount() < 0) {
            throw new InvalidPredictionRequestException("imagesCount must be >= 0");
        }
        if (request.authorApprovalRate() != null
                && (request.authorApprovalRate() < 0.0 || request.authorApprovalRate() > 1.0)) {
            throw new InvalidPredictionRequestException("authorApprovalRate must be in [0.0, 1.0]");
        }
    }

    private static double sigmoid(float logit) {
        return 1.0 / (1.0 + Math.exp(-logit));
    }

    private static double[] softmax3(float[] logits) {
        double max = Math.max(logits[0], Math.max(logits[1], logits[2]));
        double e0 = Math.exp(logits[0] - max);
        double e1 = Math.exp(logits[1] - max);
        double e2 = Math.exp(logits[2] - max);
        double sum = e0 + e1 + e2;
        return new double[]{e0 / sum, e1 / sum, e2 / sum};
    }

    private static int argmax3(double[] probs) {
        if (probs[0] >= probs[1] && probs[0] >= probs[2]) {
            return 0;
        }
        return probs[1] >= probs[2] ? 1 : 2;
    }
}