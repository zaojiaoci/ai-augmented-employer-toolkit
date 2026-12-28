package io.github.aiaugmentedemployertoolkit.service.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

import java.util.List;
import java.util.Map;

/**
 * 给 RAG 检索结果加上「来源 + 可信度」标签，并在决策类查询中排除示意数据。
 * <p>
 * Spring AI 的 {@code QuestionAnswerAdvisor} 只把 {@code Document::getText} 拼进上下文，
 * 知识库里的 {@code credibility} 元数据到不了模型。这里在检索出口做一次装饰：
 * <ul>
 *   <li>每条片段前置 {@code [来源: xxx | 可信度: xxx]}，让模型能区分事实与示意；</li>
 *   <li>决策类查询在检索请求上追加 {@code credibility != 'illustrative'} 过滤，
 *       避免示意数据进入决策依据。</li>
 * </ul>
 * 只装饰检索出口，写入/删除仍直接委托，不影响知识库摄入。
 */
public final class CredibilityContextVectorStore implements VectorStore {

    static final String ILLUSTRATIVE = "illustrative";
    static final String DECISION_FILTER = "credibility != 'illustrative'";

    private final VectorStore delegate;

    public CredibilityContextVectorStore(VectorStore delegate) {
        this.delegate = delegate;
    }

    @Override
    public void add(List<Document> documents) {
        delegate.add(documents);
    }

    @Override
    public void delete(List<String> idList) {
        delegate.delete(idList);
    }

    @Override
    public void delete(Filter.Expression filterExpression) {
        delegate.delete(filterExpression);
    }

    @Override
    public List<Document> similaritySearch(SearchRequest request) {
        boolean decision = QueryIntent.isDecisionQuery(request.getQuery());
        SearchRequest effective = request;
        if (decision && !request.hasFilterExpression()) {
            effective = SearchRequest.from(request)
                    .filterExpression(DECISION_FILTER)
                    .build();
        }

        List<Document> documents = delegate.similaritySearch(effective);
        if (documents == null || documents.isEmpty()) {
            return List.of();
        }
        return documents.stream()
                // 已有自定义过滤条件时，检索层可能仍返回示意数据，这里再兜一层
                .filter(document -> !decision || !ILLUSTRATIVE.equals(credibilityOf(document)))
                .map(this::label)
                .toList();
    }

    private Document label(Document document) {
        String source = metadataOf(document, "source", "未知来源");
        String credibility = metadataOf(document, "credibility", "unknown");
        String text = "[来源: " + source + " | 可信度: " + credibility + "]\n"
                + (document.getText() == null ? "" : document.getText());
        return new Document(document.getId(), text, document.getMetadata());
    }

    private static String credibilityOf(Document document) {
        return metadataOf(document, "credibility", "unknown");
    }

    private static String metadataOf(Document document, String key, String fallback) {
        Map<String, Object> metadata = document.getMetadata();
        Object value = metadata == null ? null : metadata.get(key);
        return value == null || value.toString().isBlank() ? fallback : value.toString();
    }
}
