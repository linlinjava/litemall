package org.linlinjava.litemall.core.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * 业务指标计数器测试：指标名/tag 取值、errno 归类规则、返回值不变与无注册表降级。
 */
public class BusinessMetricsTest {

    private MeterRegistry registry;
    private BusinessMetrics metrics;

    @BeforeEach
    public void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new BusinessMetrics(registry);
    }

    private static Map<String, Object> body(Object errno) {
        Map<String, Object> map = new HashMap<String, Object>();
        if (errno != null) {
            map.put("errno", errno);
        }
        map.put("errmsg", "msg");
        return map;
    }

    private double count(String name, String... tags) {
        Counter counter = registry.find(name).tags(tags).counter();
        return counter == null ? 0d : counter.count();
    }

    @Test
    public void orderSubmitCountsByClassifiedResult() {
        Map<String, Object> ok = body(0);
        Map<String, Object> rejected = body(501);
        Map<String, Object> error = body(502);

        assertSame(ok, metrics.recordOrderSubmit(ok), "必须返回原对象引用");
        assertSame(rejected, metrics.recordOrderSubmit(rejected));
        assertSame(error, metrics.recordOrderSubmit(error));
        assertEquals(error, metrics.recordOrderSubmit(error));

        assertEquals(1d, count("litemall_order_submit_total", "result", "success"));
        assertEquals(1d, count("litemall_order_submit_total", "result", "rejected"));
        assertEquals(2d, count("litemall_order_submit_total", "result", "error"));
    }

    @Test
    public void payNotifyCountsSuccessAndFail() {
        metrics.recordPayNotify(body(0));
        metrics.recordPayNotify(body(501));
        metrics.recordPayNotify(body(502));

        assertEquals(1d, count("litemall_pay_notify_total", "result", "success"));
        assertEquals(2d, count("litemall_pay_notify_total", "result", "fail"));
    }

    @Test
    public void refundCountsSuccessAndFail() {
        metrics.recordRefund(body(0));
        metrics.recordRefund(body(505));
        metrics.recordRefund(body(702));

        assertEquals(1d, count("litemall_refund_total", "result", "success"));
        assertEquals(2d, count("litemall_refund_total", "result", "fail"));
    }

    @Test
    public void orderTimeoutCancelCountsThreeOutcomes() {
        metrics.recordOrderTimeoutCancel("success");
        metrics.recordOrderTimeoutCancel("skipped");
        metrics.recordOrderTimeoutCancel("error");
        metrics.recordOrderTimeoutCancel("unexpected");

        assertEquals(1d, count("litemall_order_timeout_cancel_total", "result", "success"));
        assertEquals(1d, count("litemall_order_timeout_cancel_total", "result", "skipped"));
        assertEquals(2d, count("litemall_order_timeout_cancel_total", "result", "error"));
    }

    @Test
    public void rateLimitedCountsByRule() {
        metrics.recordRateLimited("sensitive");
        metrics.recordRateLimited("global");
        metrics.recordRateLimited("global");

        assertEquals(1d, count("litemall_rate_limit_rejected_total", "rule", "sensitive"));
        assertEquals(2d, count("litemall_rate_limit_rejected_total", "rule", "global"));
    }

    @Test
    public void scheduledJobCountsByTaskAndResult() {
        metrics.recordScheduledJob("order_unconfirm", true);
        metrics.recordScheduledJob("order_comment", false);
        metrics.recordScheduledJob("coupon_expired", true);
        metrics.recordScheduledJob("db_backup", false);
        metrics.recordScheduledJob("db_backup", false);
        metrics.recordScheduledJob("unknown_task", true);

        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_unconfirm", "result", "success"));
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_comment", "result", "fail"));
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "coupon_expired", "result", "success"));
        assertEquals(2d, count("litemall_scheduled_job_total", "task", "db_backup", "result", "fail"));
        assertEquals(0d, count("litemall_scheduled_job_total", "task", "unknown_task", "result", "success"));
    }

    @Test
    public void classifyCoversAllErrnoShapes() {
        assertEquals("success", BusinessMetrics.classify(body(0)));
        assertEquals("success", BusinessMetrics.classify(body("0")));
        assertEquals("success", BusinessMetrics.classify(body(" 0 ")));

        assertEquals("error", BusinessMetrics.classify(body(-1)));
        assertEquals("error", BusinessMetrics.classify(body(502)));
        assertEquals("error", BusinessMetrics.classify(body("502")));
        assertEquals("error", BusinessMetrics.classify(body(" 502 ")));
        assertEquals("error", BusinessMetrics.classify(body(505)));
        assertEquals("error", BusinessMetrics.classify(body(502L)));
        assertEquals("error", BusinessMetrics.classify(body("-1")));

        assertEquals("rejected", BusinessMetrics.classify(body(501)));
        assertEquals("rejected", BusinessMetrics.classify(body(702)));
        assertEquals("rejected", BusinessMetrics.classify(body("501")));
        assertEquals("rejected", BusinessMetrics.classify(body(null)));
        assertEquals("rejected", BusinessMetrics.classify(new HashMap<String, Object>()));
        assertEquals("rejected", BusinessMetrics.classify(null));
        assertEquals("rejected", BusinessMetrics.classify("not a map"));
        assertEquals("rejected", BusinessMetrics.classify(200));
        assertEquals("rejected", BusinessMetrics.classify(body("abc")));
        assertEquals("rejected", BusinessMetrics.classify(body("")));
        assertEquals("rejected", BusinessMetrics.classify(body(502.5d)));
    }

    @Test
    public void nullRegistryIsSafeNoOp() {
        BusinessMetrics noop = new BusinessMetrics((MeterRegistry) null);
        Map<String, Object> body = body(0);

        assertSame(body, noop.recordOrderSubmit(body));
        assertSame(body, noop.recordPayNotify(body));
        assertSame(body, noop.recordRefund(body));
        noop.recordOrderTimeoutCancel("success");
        noop.recordRateLimited("global");
        noop.recordScheduledJob("db_backup", true);

        // 无注册表时不应有任何副作用或异常
        assertEquals("success", BusinessMetrics.classify(body));
    }

    @Test
    public void objectProviderConstructorHandlesMissingAndPresentRegistry() {
        BusinessMetrics present = new BusinessMetrics(providerOf(registry));
        present.recordRateLimited("sensitive");
        assertEquals(1d, count("litemall_rate_limit_rejected_total", "rule", "sensitive"));

        BusinessMetrics absent = new BusinessMetrics(providerOf(null));
        absent.recordRateLimited("sensitive");
        assertEquals(1d, count("litemall_rate_limit_rejected_total", "rule", "sensitive"));
    }

    private static ObjectProvider<MeterRegistry> providerOf(final MeterRegistry value) {
        return new ObjectProvider<MeterRegistry>() {
            @Override
            public MeterRegistry getObject() {
                return value;
            }

            @Override
            public MeterRegistry getObject(Object... args) {
                return value;
            }

            @Override
            public MeterRegistry getIfAvailable() {
                return value;
            }

            @Override
            public MeterRegistry getIfUnique() {
                return value;
            }
        };
    }

    @Test
    public void countersArePreRegisteredAtZero() {
        assertEquals(3, registry.find("litemall_order_submit_total").counters().size());
        assertEquals(2, registry.find("litemall_pay_notify_total").counters().size());
        assertEquals(2, registry.find("litemall_refund_total").counters().size());
        assertEquals(3, registry.find("litemall_order_timeout_cancel_total").counters().size());
        assertEquals(2, registry.find("litemall_rate_limit_rejected_total").counters().size());
        assertEquals(8, registry.find("litemall_scheduled_job_total").counters().size());
        assertEquals(0d, count("litemall_order_submit_total", "result", "success"));
    }
}
