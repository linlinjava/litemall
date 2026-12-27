package org.linlinjava.litemall.core.security;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 令牌桶限流器单元测试：突发容量、按速率补充、按 key 隔离、
 * 拒绝等待时长估算、空闲清理与并发扣减原子性。
 * 使用可注入的假时钟确定性模拟时间流逝，不依赖真实等待。
 */
public class RateLimiterTest {

    /** 假时钟：测试内手动推进 */
    private final long[] clock = {1_000_000L};

    private RateLimiter newLimiter() {
        return new RateLimiter(() -> clock[0]);
    }

    @Test
    public void burstCapacityAllowsThenRejects() {
        RateLimiter limiter = newLimiter();
        for (int i = 0; i < 3; i++) {
            assertEquals(0, limiter.tryAcquire("ip", 1, 3), "突发容量内应放行");
        }
        long wait = limiter.tryAcquire("ip", 1, 3);
        assertTrue(wait > 0, "超出突发容量应被限流");
        assertEquals(1000, wait, "速率 1/秒时距下一枚令牌应为 1000ms");
    }

    @Test
    public void tokensRefillOverTime() {
        RateLimiter limiter = newLimiter();
        assertEquals(0, limiter.tryAcquire("ip", 1, 1));
        assertTrue(limiter.tryAcquire("ip", 1, 1) > 0);
        clock[0] += 1000;
        assertEquals(0, limiter.tryAcquire("ip", 1, 1), "1 秒后应补充一枚令牌");
        assertTrue(limiter.tryAcquire("ip", 1, 1) > 0, "补充的令牌仅一枚");
    }

    @Test
    public void fractionalRefillAccumulates() {
        RateLimiter limiter = newLimiter();
        for (int i = 0; i < 10; i++) {
            assertEquals(0, limiter.tryAcquire("ip", 10, 10));
        }
        clock[0] += 100;
        assertEquals(0, limiter.tryAcquire("ip", 10, 10), "10/秒速率下 100ms 应补充一枚令牌");
        assertTrue(limiter.tryAcquire("ip", 10, 10) > 0);
    }

    @Test
    public void refillIsCappedAtBurstCapacity() {
        RateLimiter limiter = newLimiter();
        assertEquals(0, limiter.tryAcquire("ip", 1, 2));
        clock[0] += 3_600_000;
        assertEquals(0, limiter.tryAcquire("ip", 1, 2));
        assertEquals(0, limiter.tryAcquire("ip", 1, 2));
        assertTrue(limiter.tryAcquire("ip", 1, 2) > 0, "长时间空闲后令牌也不应超过桶容量");
    }

    @Test
    public void keysAreIsolated() {
        RateLimiter limiter = newLimiter();
        assertEquals(0, limiter.tryAcquire("a", 1, 1));
        assertTrue(limiter.tryAcquire("a", 1, 1) > 0);
        assertEquals(0, limiter.tryAcquire("b", 1, 1), "其他 key 不受影响");
    }

    @Test
    public void waitEstimateMatchesRate() {
        RateLimiter limiter = newLimiter();
        assertEquals(0, limiter.tryAcquire("ip", 2, 1));
        assertEquals(500, limiter.tryAcquire("ip", 2, 1), "速率 2/秒时等待应为 500ms");
    }

    @Test
    public void nonPositiveConfigMeansUnlimited() {
        RateLimiter limiter = newLimiter();
        for (int i = 0; i < 100; i++) {
            assertEquals(0, limiter.tryAcquire("ip", 0, 10), "速率非正视为不限速");
            assertEquals(0, limiter.tryAcquire("ip", 1, 0), "容量非正视为不限速");
        }
    }

    @Test
    public void staleKeysArePruned() {
        RateLimiter limiter = newLimiter();
        for (int i = 0; i < 4096; i++) {
            limiter.tryAcquire("ip-" + i, 1, 5);
        }
        assertEquals(4096, limiter.trackedKeyCount());
        clock[0] += 10 * 60 * 1000L + 1;
        limiter.tryAcquire("fresh", 1, 5);
        assertEquals(1, limiter.trackedKeyCount(), "空闲超过 10 分钟的桶应被清理");
    }

    @Test
    public void concurrentAcquireNeverExceedsBurst() throws Exception {
        // 固定时钟排除补充干扰：200 个并发请求抢 100 枚令牌，放行数必须恰好 100
        RateLimiter limiter = new RateLimiter(() -> 1_000_000L);
        int threads = 8;
        int attempts = 200;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger passed = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int perThread = attempts / threads;
            futures.add(pool.submit(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < perThread; i++) {
                    if (limiter.tryAcquire("hot", 1, 100) == 0) {
                        passed.incrementAndGet();
                    }
                }
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertEquals(100, passed.get(), "并发扣减必须原子，放行数恰为桶容量");
    }
}