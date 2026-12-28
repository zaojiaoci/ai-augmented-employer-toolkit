package io.github.aiaugmentedemployertoolkit.service.trace;

/**
 * 一次工具调用的元数据，仅用于 trace。
 */
public record ToolCall(
        String name,
        String arguments,
        long durationMs,
        boolean success,
        String error
) {
}
