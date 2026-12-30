package org.linlinjava.litemall.wx.task;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.monitor.BusinessMetrics;
import org.linlinjava.litemall.core.monitor.LitemallMetrics;
import org.linlinjava.litemall.core.util.BeanUtil;
import org.linlinjava.litemall.wx.service.WxOrderService;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 超时取消任务埋点验收：OrderUnpaidTask 非 Spring bean，经静态门面 LitemallMetrics 记录，
 * 三个出口（success / skipped / error）分别落对应 result 标签；
 * 门面未绑定 BusinessMetrics 时任务仍必须正常完成，不得因埋点失败抛出异常。
 */
public class OrderUnpaidTaskMetricsAcceptanceTest {

    private static class StubWxOrderService extends WxOrderService {
        boolean cancelled = true;
        RuntimeException failure;

        @Override
        public boolean cancelUnpaidFlow(Integer orderId, Short targetStatus) {
            if (failure != null) {
                throw failure;
            }
            return cancelled;
        }
    }

    private SimpleMeterRegistry registry;
    private BusinessMetrics metrics;
    private StubWxOrderService stubService;
    private Object previousContext;

    @BeforeEach
    public void setUp() {
        LitemallMetrics.clear();
        registry = new SimpleMeterRegistry();
        metrics = new BusinessMetrics(registry);
        stubService = new StubWxOrderService();
        previousContext = ReflectionTestUtils.getField(BeanUtil.class, "context");
    }

    @AfterEach
    public void tearDown() {
        LitemallMetrics.clear();
        ReflectionTestUtils.setField(BeanUtil.class, "context", previousContext);
    }

    private GenericApplicationContext contextWith(boolean withMetrics) {
        GenericApplicationContext ctx = new GenericApplicationContext();
        ctx.getBeanFactory().registerSingleton("wxOrderService", stubService);
        ctx.refresh();
        ReflectionTestUtils.setField(BeanUtil.class, "context", ctx);
        if (withMetrics) {
            LitemallMetrics.bind(metrics);
        } else {
            LitemallMetrics.clear();
        }
        return ctx;
    }

    private double timeoutCount(String result) {
        Counter counter = registry.find("litemall_order_timeout_cancel_total")
                .tag("result", result).counter();
        return counter == null ? -1d : counter.count();
    }

    @Test
    public void cancelSucceededRecordsSuccess() {
        contextWith(true);
        stubService.cancelled = true;

        new OrderUnpaidTask(101, 0).run();

        assertEquals(1d, timeoutCount("success"));
        assertEquals(0d, timeoutCount("skipped"));
        assertEquals(0d, timeoutCount("error"));
    }

    @Test
    public void alreadyPaidOrCancelledRecordsSkipped() {
        contextWith(true);
        stubService.cancelled = false;

        new OrderUnpaidTask(102, 0).run();

        assertEquals(0d, timeoutCount("success"));
        assertEquals(1d, timeoutCount("skipped"));
        assertEquals(0d, timeoutCount("error"));
    }

    @Test
    public void flowExceptionRecordsErrorAndTaskSwallowsIt() {
        contextWith(true);
        stubService.failure = new IllegalStateException("模拟取消失败");

        // 任务本身捕获异常并记录指标，不向外抛出（原有语义）
        new OrderUnpaidTask(103, 0).run();

        assertEquals(0d, timeoutCount("success"));
        assertEquals(0d, timeoutCount("skipped"));
        assertEquals(1d, timeoutCount("error"));
    }

    @Test
    public void missingBusinessMetricsBeanDoesNotBreakTask() {
        contextWith(false);
        stubService.cancelled = true;

        // 容器里没有 BusinessMetrics：记录指标必须静默跳过，任务正常走完
        new OrderUnpaidTask(104, 0).run();

        assertEquals(0d, timeoutCount("success"), "无 bean 时不应有任何计数");
    }

    @Test
    public void missingBusinessMetricsBeanStillHandlesSkippedBranch() {
        contextWith(false);
        stubService.cancelled = false;

        new OrderUnpaidTask(105, 0).run();

        assertEquals(0d, timeoutCount("skipped"));
    }

    @Test
    public void taskDoesNotRequireBeingSpringBean() {
        // 直接 new 出来的任务可运行（依赖经 BeanUtil 静态获取）
        assertNotNull(new OrderUnpaidTask(106, 0));
        contextWith(true);
        stubService.cancelled = true;
        new OrderUnpaidTask(106, 0).run();
        assertTrue(timeoutCount("success") >= 1d);
    }
}
