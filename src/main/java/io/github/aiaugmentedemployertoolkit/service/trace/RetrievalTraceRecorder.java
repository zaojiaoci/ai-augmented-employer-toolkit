package io.github.aiaugmentedemployertoolkit.service.trace;

import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

/**
 * 从模型响应元数据中提取 RAG 召回与模型信息，写回当前请求的 trace。
 * <p>
 * {@code QuestionAnswerAdvisor} 会把召回文档放进响应元数据
 * {@code qa_retrieved_documents}，这里只读取 docId / source / credibility，不记录正文。
 */
public final class RetrievalTraceRecorder {

    private RetrievalTraceRecorder() {
    }

    public static void record(AnalysisContext context, ChatResponse response) {
        if (context == null || response == null || response.getMetadata() == null) {
            return;
        }
        var metadata = response.getMetadata();
        String model = metadata.getModel();
        if (model != null && !model.isBlank()) {
            context.getTraceSession().setModelInfo(model, "provider-default");
        }
        context.getTraceSession().setPromptVersion(context.getPromptVersion());

        Object value = metadata.get(QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS);
        if (!(value instanceof List<?> documents)) {
            return;
        }
        List<RetrievedDocument> recorded = documents.stream()
                .filter(Document.class::isInstance)
                .map(Document.class::cast)
                .map(RetrievalTraceRecorder::toRecord)
                .toList();
        context.getTraceSession().recordRetrieval(recorded);
    }

    private static RetrievedDocument toRecord(Document document) {
        Map<String, Object> metadata = document.getMetadata();
        return new RetrievedDocument(document.getId(), valueOf(metadata, "source"),
                valueOf(metadata, "credibility"));
    }

    private static String valueOf(Map<String, Object> metadata, String key) {
        Object value = metadata == null ? null : metadata.get(key);
        return value == null ? "unknown" : value.toString();
    }
}
