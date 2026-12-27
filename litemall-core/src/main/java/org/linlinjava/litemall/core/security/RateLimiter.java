package org.linlinjava.litemall.core.security;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 内存令牌桶限流器：按 key（通常为客户端 IP 或 "维度|IP"）独立限速。
 * <p>
 * 每个 key 对应一个令牌桶：以固定速率补充令牌、容量上限即突发上限，
 * 请求消耗一枚令牌，桶空则拒绝。补充与扣减在 {@link ConcurrentHashMap#compute}
 * 内原子完成，同一 key 并发安全，不同 key 互不阻塞。
 * <p>
 * 内存有界：跟踪的 key 数量达到阈值后，顺带清理长时间无访问的桶，
 * 防止海量来源 IP 导致内存无限增长。
 * <p>
 * 注意：内存态计数适用于单实例部署；多实例部署需替换为 Redis 等共享存储。
 */
@Component
public class RateLimiter {

    /** 触发过期清理的 key 数量阈值 */
    private static final int PRUNE_THRESHOLD = 4096;
    /** 桶的空闲过期时长（毫秒）：10 分钟无访问即可丢弃（令牌早已补满，重建无副作用） */
    private static final long IDLE_TTL_MILLIS = 10 * 60 * 1000L;

    /** 令牌桶状态：剩余令牌、上次补充时间、上次访问时间（用于过期清理） */
    private static final class Bucket {
        double tokens;
        long lastRefillMillis;
        long lastAccessMillis;

        Bucket(double tokens, long now) {
            this.tokens = tokens;
            this.lastRefillMillis = now;
            this.lastAccessMillis = now;
        }
    }

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    /** 毫秒时钟，测试可注入假时钟确定性地模拟时间流逝 */
    private final LongSupplier clock;

    public RateLimiter() {
        this(System::currentTimeMillis);
    }

    public RateLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * 尝试为指定 key 获取一枚令牌。
     *
     * @param key             限流维度标识（如 "global|1.2.3.4"）
     * @param permitsPerSecond 令牌补充速率（枚/秒）；小于等于 0 视为不限速
     * @param burstCapacity   桶容量（突发上限）；小于等于 0 视为不限速
     * @return 0 表示放行；大于 0 表示被限流，值为距下一枚令牌可用的估算毫秒数
     */
    public long tryAcquire(String key, double permitsPerSecond, int burstCapacity) {
        // 配置异常时放行而非拒绝，避免错误配置把全站锁死
        if (permitsPerSecond <= 0 || burstCapacity <= 0) {
            return 0;
        }
        long now = clock.getAsLong();
        pruneIfNeeded(now);
        final long[] waitMillis = new long[1];
        buckets.compute(key, (k, bucket) -> {
            if (bucket == null) {
                bucket = new Bucket(burstCapacity, now);
            } else {
                long elapsed = now - bucket.lastRefillMillis;
                if (elapsed > 0) {
                    bucket.tokens = Math.min(burstCapacity,
                            bucket.tokens + elapsed / 1000.0 * permitsPerSecond);
                    bucket.lastRefillMillis = now;
                }
            }
            bucket.lastAccessMillis = now;
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                waitMillis[0] = 0;
            } else {
                waitMillis[0] = (long) Math.ceil((1.0 - bucket.tokens) / permitsPerSecond * 1000.0);
            }
            return bucket;
        });
        return waitMillis[0];
    }

    /** 当前跟踪的 key 数量（供测试与观测使用） */
    public int trackedKeyCount() {
        return buckets.size();
    }

    /**
     * key 数量达到阈值时清理空闲桶，防止内存无限增长。
     */
    private void pruneIfNeeded(long now) {
        if (buckets.size() < PRUNE_THRESHOLD) {
            return;
        }
        buckets.values().removeIf(bucket -> now - bucket.lastAccessMillis >= IDLE_TTL_MILLIS);
    }
}