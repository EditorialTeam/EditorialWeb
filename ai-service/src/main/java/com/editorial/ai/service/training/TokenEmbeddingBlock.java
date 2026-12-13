package com.editorial.ai.service.training;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.index.NDIndex;
import ai.djl.ndarray.types.DataType;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.AbstractBlock;
import ai.djl.nn.Parameter;
import ai.djl.training.ParameterStore;
import ai.djl.util.PairList;

public class TokenEmbeddingBlock extends AbstractBlock {

    private static final byte VERSION = 1;

    private final int embeddingDim;
    private final Parameter weight;

    public TokenEmbeddingBlock(int vocabSize, int embeddingDim) {
        super(VERSION);
        if (vocabSize <= 0) {
            throw new IllegalArgumentException("vocabSize must be > 0, got: " + vocabSize);
        }
        if (embeddingDim <= 0) {
            throw new IllegalArgumentException("embeddingDim must be > 0, got: " + embeddingDim);
        }
        this.embeddingDim = embeddingDim;
        this.weight = addParameter(Parameter.builder()
                .setName("weight")
                .setType(Parameter.Type.WEIGHT)
                .optShape(new Shape(vocabSize, embeddingDim))
                .build());
    }

    @Override
    protected NDList forwardInternal(
            ParameterStore parameterStore,
            NDList inputs,
            boolean training,
            PairList<String, Object> params) {
        NDArray tokenIds = inputs.singletonOrThrow();
        Shape inputShape = tokenIds.getShape();
        if (inputShape.dimension() != 2) {
            throw new IllegalArgumentException(
                    "Expected 2D tokenIds [batch, seqLen], got shape: " + inputShape);
        }

        long batchSize = inputShape.get(0);
        long seqLen = inputShape.get(1);

        NDManager batchManager = tokenIds.getManager();
        NDArray weightMatrix = parameterStore.getValue(weight, tokenIds.getDevice(), training);
        NDArray flatIds = tokenIds.toType(DataType.INT64, false).reshape(-1);
        NDArray flatEmb = weightMatrix.get(flatIds);
        flatEmb.attach(batchManager);
        NDArray embeddings = flatEmb.reshape(batchSize, seqLen, embeddingDim);
        embeddings.attach(batchManager);

        return new NDList(embeddings);
    }

    @Override
    protected void initializeChildBlocks(NDManager manager, DataType dataType, Shape... inputShapes) {
    }

    @Override
    public Shape[] getOutputShapes(Shape[] inputShapes) {
        Shape inputShape = inputShapes[0];
        return new Shape[]{new Shape(inputShape.get(0), inputShape.get(1), embeddingDim)};
    }
}