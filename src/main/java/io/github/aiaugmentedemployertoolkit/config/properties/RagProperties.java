package io.github.aiaugmentedemployertoolkit.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * RAG 检索与知识库切块配置，对应 {@code app.rag.*}。
 */
@ConfigurationProperties(prefix = "app.rag")
public record RagProperties(
        @DefaultValue("false") boolean rerankEnabled,
        @DefaultValue("5") int topK,
        @DefaultValue("0.6") double similarityThreshold,
        @DefaultValue("20") int rerankTopK,
        @DefaultValue("0.3") double rerankMinScore,
        @DefaultValue("600") int chunkSize) {

    public RagProperties {
        topK = Math.max(1, topK);
        rerankTopK = Math.max(1, rerankTopK);
        similarityThreshold = Math.max(0.0, Math.min(1.0, similarityThreshold));
        rerankMinScore = Math.max(0.0, Math.min(1.0, rerankMinScore));
        chunkSize = Math.max(1, chunkSize);
    }
}
