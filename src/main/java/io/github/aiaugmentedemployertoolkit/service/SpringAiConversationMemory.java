package io.github.aiaugmentedemployertoolkit.service;

import io.github.aiaugmentedemployertoolkit.config.properties.MemoryProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 基于 Spring AI {@link ChatMemory} 的会话记忆。
 * <p>
 * 消息窗口裁剪交给官方 {@code MessageWindowChatMemory}，本项目只保留两层生命周期治理：
 * TTL 过期清理与会话数上限。这样既去掉了自研窗口算法，又避免内存会话无限增长。
 * 后续接入 Redis/JDBC 时，只需替换 {@code ChatMemoryRepository}，业务层无需改动。
 */
@Component
public class SpringAiConversationMemory implements ConversationMemory {

    private static final Logger log = LoggerFactory.getLogger(SpringAiConversationMemory.class);

    private final ChatMemory chatMemory;
    private final Map<String, Long> lastAccess = new ConcurrentHashMap<>();
    private final long ttlMillis;
    private final int maxSessions;

    @Autowired
    public SpringAiConversationMemory(MemoryProperties properties) {
        this(properties.maxMessages(),
                Duration.ofMinutes(properties.ttlMinutes()),
                properties.maxSessions());
    }

    public SpringAiConversationMemory(int maxMessages, Duration ttl, int maxSessions) {
        this.chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(Math.max(2, maxMessages))
                .build();
        this.ttlMillis = Math.max(1, ttl == null ? Duration.ofMinutes(60).toMillis() : ttl.toMillis());
        this.maxSessions = Math.max(1, maxSessions);
    }

    @Override
    public List<Message> history(String sessionId) {
        if (isBlank(sessionId) || !lastAccess.containsKey(sessionId)) {
            return List.of();
        }
        touch(sessionId);
        synchronized (chatMemory) {
            return List.copyOf(chatMemory.get(sessionId));
        }
    }

    @Override
    public void append(String sessionId, String userText, String assistantText) {
        if (isBlank(sessionId)) {
            return;
        }
        touch(sessionId);
        synchronized (chatMemory) {
            chatMemory.add(sessionId, List.of(new UserMessage(userText), new AssistantMessage(assistantText)));
        }
        if (lastAccess.size() > maxSessions) {
            enforceMaxSessions();
        }
    }

    @Override
    public int evictExpired() {
        long now = System.currentTimeMillis();
        int removed = 0;
        for (String sessionId : new ArrayList<>(lastAccess.keySet())) {
            Long accessed = lastAccess.get(sessionId);
            if (accessed != null && now - accessed > ttlMillis && lastAccess.remove(sessionId, accessed)) {
                synchronized (chatMemory) {
                    chatMemory.clear(sessionId);
                }
                removed++;
            }
        }
        if (removed > 0) {
            log.debug("会话记忆清理：移除 {} 个过期会话，剩余 {}", removed, lastAccess.size());
        }
        return removed;
    }

    @Scheduled(fixedDelayString = "${app.memory.cleanup-interval-ms:600000}")
    public void scheduledEvict() {
        evictExpired();
    }

    @Override
    public void clear(String sessionId) {
        if (sessionId == null) {
            return;
        }
        lastAccess.remove(sessionId);
        synchronized (chatMemory) {
            chatMemory.clear(sessionId);
        }
        log.debug("已清空会话上下文 session={}", sessionId);
    }

    @Override
    public int sessionCount() {
        return lastAccess.size();
    }

    long ttlMillis() {
        return ttlMillis;
    }

    private void touch(String sessionId) {
        lastAccess.put(sessionId, System.currentTimeMillis());
    }

    private void enforceMaxSessions() {
        evictExpired();
        while (lastAccess.size() > maxSessions) {
            String lru = null;
            long oldest = Long.MAX_VALUE;
            for (Map.Entry<String, Long> entry : lastAccess.entrySet()) {
                if (entry.getValue() < oldest) {
                    oldest = entry.getValue();
                    lru = entry.getKey();
                }
            }
            if (lru == null || lastAccess.remove(lru) == null) {
                break;
            }
            synchronized (chatMemory) {
                chatMemory.clear(lru);
            }
            log.warn("会话数超过上限 {}，淘汰最久未访问会话", maxSessions);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
