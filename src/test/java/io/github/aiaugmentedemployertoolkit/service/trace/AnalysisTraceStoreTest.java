package io.github.aiaugmentedemployertoolkit.service.trace;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisTraceStoreTest {

    @Test
    void keepsOnlyRecentRecordsWithinLimit() {
        AnalysisTraceStore store = new AnalysisTraceStore(2);

        store.record(trace("a"));
        store.record(trace("b"));
        store.record(trace("c"));

        assertTrue(store.find("a").isEmpty());
        assertTrue(store.find("b").isPresent());
        assertEquals(List.of("c", "b"),
                store.recent(10).stream().map(AnalysisTrace::requestId).toList());
    }

    @Test
    void ignoresNullTrace() {
        AnalysisTraceStore store = new AnalysisTraceStore(2);

        store.record(null);

        assertTrue(store.recent(10).isEmpty());
        assertTrue(store.find(null).isEmpty());
    }

    private static AnalysisTrace trace(String requestId) {
        return new AnalysisTrace(requestId, "SYNC", null, 0L, 0L,
                TraceStatus.OK, 0, List.of(), null, null,
                null, null, null, List.of(), List.of());
    }
}
