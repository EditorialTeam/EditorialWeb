package com.editorial.ai.service.training;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDArrays;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.DataType;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.AbstractBlock;
import ai.djl.nn.Activation;
import ai.djl.nn.Block;
import ai.djl.nn.core.Linear;
import ai.djl.nn.norm.Dropout;
import ai.djl.nn.recurrent.LSTM;
import ai.djl.training.ParameterStore;
import ai.djl.util.PairList;

public class MultiTaskArticleBlock extends AbstractBlock {

    private static final byte VERSION = 1;

    public static final int EMBEDDING_DIM = 128;
    public static final int LSTM_HIDDEN_SIZE = 128;
    public static final int LSTM_NUM_LAYERS = 2;
    public static final int TEXT_PROJECTION_DIM = 256;
    public static final int META_FEATURES_DIM = 8;
    public static final int SHARED_HIDDEN_DIM = 128;
    public static final float DROPOUT_RATE = 0.3f;
    public static final int POOLED_DIM = LSTM_HIDDEN_SIZE * 2 * 3;

    private final Block embedding;
    private final Block embDropout;
    private final Block fwdLstm1;
    private final Block bwdLstm1;
    private final Block lstmDropout;
    private final Block fwdLstm2;
    private final Block bwdLstm2;
    private final Block textProjection;
    private final Block projDropout;
    private final Block sharedDense;
    private final Block sharedDropout;
    private final Block approvalHead;
    private final Block engagementHead;

    public MultiTaskArticleBlock(int vocabSize) {
        super(VERSION);

        this.embedding = addChildBlock("embedding",
                new TokenEmbeddingBlock(vocabSize, EMBEDDING_DIM));

        this.embDropout = addChildBlock("embDropout", Dropout.builder()
                .optRate(DROPOUT_RATE)
                .build());

        this.fwdLstm1 = addChildBlock("fwdLstm1", buildUniLstm(false));
        this.bwdLstm1 = addChildBlock("bwdLstm1", buildUniLstm(false));

        this.lstmDropout = addChildBlock("lstmDropout", Dropout.builder()
                .optRate(DROPOUT_RATE)
                .build());

        this.fwdLstm2 = addChildBlock("fwdLstm2", buildUniLstm(true));
        this.bwdLstm2 = addChildBlock("bwdLstm2", buildUniLstm(true));

        this.textProjection = addChildBlock("textProjection", Linear.builder()
                .setUnits(TEXT_PROJECTION_DIM)
                .build());

        this.projDropout = addChildBlock("projDropout", Dropout.builder()
                .optRate(DROPOUT_RATE)
                .build());

        this.sharedDense = addChildBlock("sharedDense", Linear.builder()
                .setUnits(SHARED_HIDDEN_DIM)
                .build());

        this.sharedDropout = addChildBlock("sharedDropout", Dropout.builder()
                .optRate(DROPOUT_RATE)
                .build());

        this.approvalHead = addChildBlock("approvalHead", Linear.builder()
                .setUnits(1)
                .build());

        this.engagementHead = addChildBlock("engagementHead", Linear.builder()
                .setUnits(3)
                .build());
    }

    private static Block buildUniLstm(boolean returnState) {
        return LSTM.builder()
                .setStateSize(LSTM_HIDDEN_SIZE)
                .setNumLayers(1)
                .optBidirectional(false)
                .optDropRate(0f)
                .optBatchFirst(true)
                .optReturnState(returnState)
                .build();
    }

    @Override
    protected NDList forwardInternal(
            ParameterStore parameterStore,
            NDList inputs,
            boolean training,
            PairList<String, Object> params
    ) {
        NDArray tokenIds = inputs.get(0);
        NDArray attentionMask = inputs.get(1);
        NDArray metaFeatures = inputs.get(2);

        NDArray mask3d = attentionMask.expandDims(-1);

        // embedding + обнуление PAD + Dropout
        NDArray emb = embedding.forward(parameterStore, new NDList(tokenIds), training, params)
                .singletonOrThrow();
        emb = emb.mul(mask3d);
        emb = embDropout.forward(parameterStore, new NDList(emb), training, params)
                .singletonOrThrow();

        // Слой 1 BiLSTM (fwd + bwd через flip по оси времени 1)
        NDArray fwd1 = fwdLstm1.forward(parameterStore, new NDList(emb), training, params)
                .singletonOrThrow();
        NDArray bwd1 = bwdLstm1.forward(parameterStore, new NDList(emb.flip(1)), training, params)
                .singletonOrThrow()
                .flip(1);
        NDArray h1 = NDArrays.concat(new NDList(fwd1, bwd1), 2); // [B, T, 256]
        h1 = h1.mul(mask3d);
        h1 = lstmDropout.forward(parameterStore, new NDList(h1), training, params)
                .singletonOrThrow();

        // Слой 2 BiLSTM
        NDList fwd2Out = fwdLstm2.forward(parameterStore, new NDList(h1), training, params);
        NDList bwd2Out = bwdLstm2.forward(parameterStore, new NDList(h1.flip(1)), training, params);

        NDArray fwd2Seq = fwd2Out.get(0);          // [B, T, 128]
        NDArray bwd2Seq = bwd2Out.get(0).flip(1);  // [B, T, 128]
        NDArray seqOut = NDArrays.concat(new NDList(fwd2Seq, bwd2Seq), 2); // [B, T, 256]

        NDArray fwdHn = fwd2Out.get(1).get(0);     // [B, 128]
        NDArray bwdHn = bwd2Out.get(1).get(0);     // [B, 128]
        NDArray hLast = NDArrays.concat(new NDList(fwdHn, bwdHn), 1); // [B, 256]

        // mean Pooling
        NDArray maskedSeq = seqOut.mul(mask3d);
        NDArray lengths = mask3d.sum(new int[]{1}).maximum(1.0f);
        NDArray meanPool = maskedSeq.sum(new int[]{1}).div(lengths);

        // max Pooling
        NDArray padPenalty = mask3d.neg().add(1.0f).mul(-1e9f);
        NDArray maxPool = maskedSeq.add(padPenalty).max(new int[]{1});

        // projection 256
        NDArray pooled = NDArrays.concat(new NDList(hLast, meanPool, maxPool), 1);
        NDArray textRepr = textProjection.forward(parameterStore, new NDList(pooled), training, params)
                .singletonOrThrow();
        textRepr = Activation.relu(textRepr);
        textRepr = projDropout.forward(parameterStore, new NDList(textRepr), training, params)
                .singletonOrThrow();

        // 8 meta-features
        NDArray combined = NDArrays.concat(new NDList(textRepr, metaFeatures), 1);
        NDArray shared = sharedDense.forward(parameterStore, new NDList(combined), training, params)
                .singletonOrThrow();
        shared = Activation.relu(shared);
        shared = sharedDropout.forward(parameterStore, new NDList(shared), training, params)
                .singletonOrThrow();

        NDArray approvalLogit = approvalHead.forward(parameterStore, new NDList(shared), training, params)
                .singletonOrThrow();
        NDArray engagementLogits = engagementHead.forward(parameterStore, new NDList(shared), training, params)
                .singletonOrThrow();

        return new NDList(approvalLogit, engagementLogits);
    }

    @Override
    protected void initializeChildBlocks(NDManager manager, DataType dataType, Shape... inputShapes) {
        if (inputShapes.length != 3) {
            throw new IllegalArgumentException(
                    "Expected 3 input shapes [tokenIds, attentionMask, metaFeatures], got: " + inputShapes.length);
        }

        long batch = inputShapes[0].get(0);
        long seqLen = inputShapes[0].get(1);
        long metaDim = inputShapes[2].get(1);

        embedding.initialize(manager, DataType.FLOAT32, inputShapes[0]);

        Shape embOutShape = new Shape(batch, seqLen, EMBEDDING_DIM);
        embDropout.initialize(manager, dataType, embOutShape);
        fwdLstm1.initialize(manager, dataType, embOutShape);
        bwdLstm1.initialize(manager, dataType, embOutShape);

        Shape bilstmHiddenShape = new Shape(batch, seqLen, LSTM_HIDDEN_SIZE * 2L);
        lstmDropout.initialize(manager, dataType, bilstmHiddenShape);
        fwdLstm2.initialize(manager, dataType, bilstmHiddenShape);
        bwdLstm2.initialize(manager, dataType, bilstmHiddenShape);

        textProjection.initialize(manager, dataType, new Shape(batch, POOLED_DIM));
        projDropout.initialize(manager, dataType, new Shape(batch, TEXT_PROJECTION_DIM));

        sharedDense.initialize(manager, dataType, new Shape(batch, TEXT_PROJECTION_DIM + metaDim));
        Shape sharedShape = new Shape(batch, SHARED_HIDDEN_DIM);
        sharedDropout.initialize(manager, dataType, sharedShape);
        approvalHead.initialize(manager, dataType, sharedShape);
        engagementHead.initialize(manager, dataType, sharedShape);
    }

    @Override
    public Shape[] getOutputShapes(Shape[] inputShapes) {
        long batch = inputShapes[0].get(0);
        return new Shape[]{
                new Shape(batch, 1),
                new Shape(batch, 3)
        };
    }
}