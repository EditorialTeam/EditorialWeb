package com.editorial.ai.service.training;

import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.training.dataset.RandomAccessDataset;
import ai.djl.util.Progress;
import ai.djl.training.dataset.Record;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.EngagementLevel;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.util.ArrayList;
import java.util.List;

public class EditorialDataset extends RandomAccessDataset {
    private final List<DatasetSample> samples;
    private final TextPreprocessor textPreprocessor;
    private final Vocabulary vocabulary;
    private final ArticleFeatureExtractor featureExtractor;
    private final PreprocessingConfig preprocessingConfig;
    private List<PreparedSample> prepared;

    private record PreparedSample(
            long[] tokenIds,
            float[] attentionMask,
            float[] features,
            float approvalLabel,
            float approvalMask,
            long engagementLabel,
            float engagementMask
    ) {};

    private EditorialDataset(Builder builder) {
        super(builder);
        this.samples = builder.samples;
        this.textPreprocessor = builder.textPreprocessor;
        this.vocabulary = builder.vocabulary;
        this.featureExtractor = builder.featureExtractor;
        this.preprocessingConfig = builder.preprocessingConfig;
    }

    public static Builder builder() { return new Builder(); }

    @Setter
    @Accessors(fluent = true)
    public static final class Builder extends BaseBuilder<Builder> {
        private List<DatasetSample> samples;
        private TextPreprocessor textPreprocessor;
        private Vocabulary vocabulary;
        private ArticleFeatureExtractor featureExtractor;
        private PreprocessingConfig preprocessingConfig;

        @Override
        protected Builder self() { return this; }

        public EditorialDataset build() { return new EditorialDataset(this); }
    }

    @Override
    protected long availableSize() { return samples != null ? samples.size() : 0; }

    @Override
    public void prepare(Progress progress) {
        if (samples == null || samples.isEmpty()) { prepared = List.of(); return; }

        if (prepared != null) {
            return;
        }

        prepared = new ArrayList<>(samples.size());
        if (progress != null) {
            progress.reset("Preparing dataset", samples.size());
        }
        for (DatasetSample sample : samples) {
            TextPreprocessor.TokenizedArticle tokenized = textPreprocessor.tokenizeArticle(sample.getTitle(), sample.getContent());
            Vocabulary.EncodedSequence encoded = vocabulary.encode(tokenized.combinedTokens());
            double[] rawFeatures = featureExtractor.extractRawFeatures(
                    tokenized,
                    sample.isHasCover(),
                    sample.getImagesCount(),
                    sample.getAuthorApprovalRate(),
                    sample.isNewAuthor(),
                    preprocessingConfig.getDefaults()
            );
            float[] normFeatures = featureExtractor.transform(rawFeatures, preprocessingConfig);

            float approvalMask = (sample.isHasApprovalTarget() && sample.getApprovalLabel() != null) ? 1.0f : 0.0f;
            float approvalLabel = approvalMask > 0.0f ? sample.getApprovalLabel().floatValue() : 0.0f;

            boolean hasEng = sample.isHasEngagementTarget() && sample.getEngagementLevel() != null;
            float engagementMask = hasEng ? 1.0f : 0.0f;
            long engagementLabel = hasEng ? mapEngagementLevel(sample.getEngagementLevel()) : 0L;

            prepared.add(new PreparedSample(
                    encoded.tokenIds(),
                    encoded.attentionMask(),
                    normFeatures,
                    approvalLabel,
                    approvalMask,
                    engagementLabel,
                    engagementMask
            ));

            if (progress != null) {
                progress.increment(1);
            }
        }
    }

    @Override
    public Record get(NDManager manager, long index) {
        if (prepared == null) {
            prepare(null);
        }

        PreparedSample p = prepared.get((int) index);

        NDList data = new NDList(
                manager.create(p.tokenIds()),
                manager.create(p.attentionMask()),
                manager.create(p.features())
        );

        NDList labels = new NDList(
                manager.create(new float[]{p.approvalLabel()}),
                manager.create(new float[]{p.approvalMask()}),
                manager.create(new long[]{p.engagementLabel()}),
                manager.create(new float[]{p.engagementMask()})
        );

        return new Record(data, labels);
    }

    private long mapEngagementLevel(EngagementLevel engagementLevel) {
        return switch (engagementLevel) {
            case LOW -> 0L;
            case MEDIUM -> 1L;
            case HIGH -> 2L;
        };
    }
}
