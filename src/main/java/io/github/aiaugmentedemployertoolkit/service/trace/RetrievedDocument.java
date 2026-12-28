package io.github.aiaugmentedemployertoolkit.service.trace;

/**
 * 一次 RAG 召回片段的元数据，仅用于 trace，不记录正文。
 */
public record RetrievedDocument(
        String docId,
        String source,
        String credibility
) {
}
