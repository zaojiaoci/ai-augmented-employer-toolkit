package io.github.aiaugmentedemployertoolkit.service;

/**
 * 限流器抽象。
 * <p>
 * 管线只依赖这个接口，具体实现可以是令牌桶、Redis 计数器或网关限流，
 * 便于后续把单机限流替换成多实例共享限流。
 */
public interface RateLimiter {

    boolean tryAcquire(String key);
}
