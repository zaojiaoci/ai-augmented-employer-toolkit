package io.github.aiaugmentedemployertoolkit.service.trace;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.github.aiaugmentedemployertoolkit.config.properties.TraceProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * 请求级 trace 的落地与回查。
 * <p>
 * 每个请求产出一条 JSON 日志（便于日志系统按 requestId 检索），同时在内存里保留最近 N 条，
 * 供 {@code GET /api/trace/{requestId}} 直接回查——排查线上问题时不必再翻整段日志。
 * 只保存元数据，不保存用户输入与模型输出。
 */
@Component
public class AnalysisTraceStore {

    private static final Logger log = LoggerFactory.getLogger(AnalysisTraceStore.class);

    private final int maxRecords;
    private final ObjectMapper objectMapper;

    private final Map<String, AnalysisTrace> byId = new ConcurrentHashMap<>();
    private final Deque<String> order = new ConcurrentLinkedDeque<>();

    @Autowired
    public AnalysisTraceStore(TraceProperties properties, ObjectMapper objectMapper) {
        this(properties.maxRecords(), objectMapper);
    }

    public AnalysisTraceStore(int maxRecords) {
        this(maxRecords, new ObjectMapper());
    }

    public AnalysisTraceStore(int maxRecords, ObjectMapper objectMapper) {
        this.maxRecords = Math.max(1, maxRecords);
        this.objectMapper = objectMapper;
    }

    /**
     * 保存并输出一条 trace。传入 null 时忽略，调用方无需判空。
     */
    public void record(AnalysisTrace trace) {
        if (trace == null) {
            return;
        }
        byId.put(trace.requestId(), trace);
        order.addLast(trace.requestId());
        while (order.size() > maxRecords) {
            String oldest = order.pollFirst();
            if (oldest != null) {
                byId.remove(oldest);
            }
        }
        log.info("analysis.trace {}", toJson(trace));
    }

    public Optional<AnalysisTrace> find(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byId.get(requestId));
    }

    /**
     * 最近若干条 trace，新的在前。
     */
    public List<AnalysisTrace> recent(int limit) {
        int size = Math.max(1, Math.min(limit, maxRecords));
        List<AnalysisTrace> result = new ArrayList<>(size);
        Iterator<String> iterator = order.descendingIterator();
        while (iterator.hasNext() && result.size() < size) {
            AnalysisTrace trace = byId.get(iterator.next());
            if (trace != null) {
                result.add(trace);
            }
        }
        return result;
    }

    private String toJson(AnalysisTrace trace) {
        try {
            return objectMapper.writeValueAsString(trace);
        } catch (Exception e) {
            return String.valueOf(trace);
        }
    }
}
