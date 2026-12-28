package io.github.aiaugmentedemployertoolkit.service.rag;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CredibilityContextVectorStoreTest {

    private final VectorStore delegate = mock(VectorStore.class);
    private final CredibilityContextVectorStore store = new CredibilityContextVectorStore(delegate);

    @Test
    void labelsSourceAndCredibility() {
        when(delegate.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                document("1", "示意数据", "a.md", "illustrative"),
                document("2", "事实数据", "b.md", "reported")));

        List<Document> result = store.similaritySearch(
                SearchRequest.builder().query("总结这份岗位职责").topK(5).build());

        assertEquals(2, result.size());
        assertTrue(result.get(0).getText().startsWith("[来源: a.md | 可信度: illustrative]"));
        assertTrue(result.get(1).getText().startsWith("[来源: b.md | 可信度: reported]"));
        assertEquals("a.md", result.get(0).getMetadata().get("source"));
    }

    @Test
    void excludesIllustrativeForDecisionQueries() {
        when(delegate.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                document("1", "示意数据", "a.md", "illustrative"),
                document("2", "事实数据", "b.md", "reported")));

        List<Document> result = store.similaritySearch(
                SearchRequest.builder().query("这个岗位的替代率是多少").topK(5).build());

        assertEquals(1, result.size());
        assertTrue(result.get(0).getText().contains("可信度: reported"));

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(delegate).similaritySearch(captor.capture());
        assertNotNull(captor.getValue().getFilterExpression());
    }

    @Test
    void keepsIllustrativeWhenQueryIsDescriptive() {
        when(delegate.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                document("1", "示意数据", "a.md", "illustrative")));

        List<Document> result = store.similaritySearch(
                SearchRequest.builder().query("分析一下日常工作流程").topK(5).build());

        assertEquals(1, result.size());
        assertTrue(result.get(0).getText().contains("可信度: illustrative"));

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(delegate).similaritySearch(captor.capture());
        assertTrue(captor.getValue().getFilterExpression() == null);
    }

    private static Document document(String id, String text, String source, String credibility) {
        return new Document(id, text, Map.of("source", source, "credibility", credibility));
    }
}
