package org.linlinjava.litemall.core.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * 静态门面 {@link LitemallMetrics} 实现方单测：
 * 未绑定/解绑/清空时全部安全 no-op 且原引用透传；绑定后各方法转发到对应指标；
 * unbind 只清自己绑定的实例，不误清其他委托。
 */
public class LitemallMetricsTest {

    private SimpleMeterRegistry registry;
    private BusinessMetrics metrics;

    @BeforeEach
    public void setUp() {
        LitemallMetrics.clear();
        registry = new SimpleMeterRegistry();
        metrics = new BusinessMetrics(registry);
    }

    @AfterEach
    public void tearDown() {
        LitemallMetrics.clear();
    }

    private static Map<String, Object> body(int errno) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("errno", errno);
        map.put("errmsg", "msg");
        return map;
    }

    private double count(String name, String... tags) {
        Counter counter = registry.find(name).tags(tags).counter();
        return counter == null ? -1d : counter.count();
    }

    @Test
    public void unboundFacadeIsSafeNoOpAndReturnsSameReference() {
        Map<String, Object> result = body(0);

        assertSame(result, LitemallMetrics.orderSubmit(result));
        assertSame(result, LitemallMetrics.payNotify(result));
        assertSame(result, LitemallMetrics.refund(result));
        LitemallMetrics.orderTimeoutCancel("success");
        LitemallMetrics.rateLimited("global");
        LitemallMetrics.scheduledJob("db_backup", true);

        assertEquals(0d, count("litemall_order_submit_total", "result", "success"));
        assertEquals(0d, count("litemall_pay_notify_total", "result", "success"));
        assertEquals(0d, count("litemall_refund_total", "result", "success"));
        assertEquals(0d, count("litemall_order_timeout_cancel_total", "result", "success"));
        assertEquals(0d, count("litemall_rate_limit_rejected_total", "rule", "global"));
        assertEquals(0d, count("litemall_scheduled_job_total", "task", "db_backup", "result", "success"));
    }

    @Test
    public void constructingBusinessMetricsDirectlyDoesNotBind() {
        // new BusinessMetrics(registry) 只构造对象，不应自动成为门面委托（否则单测间互相污染）
        LitemallMetrics.orderSubmit(body(0));

        assertEquals(0d, count("litemall_order_submit_total", "result", "success"));
    }

    @Test
    public void boundFacadeForwardsAllSixEvents() {
        LitemallMetrics.bind(metrics);

        LitemallMetrics.orderSubmit(body(0));
        LitemallMetrics.payNotify(body(502));
        LitemallMetrics.refund(body(0));
        LitemallMetrics.orderTimeoutCancel("skipped");
        LitemallMetrics.rateLimited("sensitive");
        LitemallMetrics.scheduledJob("order_unconfirm", false);

        assertEquals(1d, count("litemall_order_submit_total", "result", "success"));
        assertEquals(1d, count("litemall_pay_notify_total", "result", "fail"));
        assertEquals(1d, count("litemall_refund_total", "result", "success"));
        assertEquals(1d, count("litemall_order_timeout_cancel_total", "result", "skipped"));
        assertEquals(1d, count("litemall_rate_limit_rejected_total", "rule", "sensitive"));
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_unconfirm", "result", "fail"));
    }

    @Test
    public void resultMethodsReturnOriginalReferenceEvenIfDelegateReturnsOther() {
        BusinessMetrics weird = new BusinessMetrics(registry) {
            @Override
            public Object recordOrderSubmit(Object result) {
                return "changed";
            }

            @Override
            public Object recordPayNotify(Object result) {
                return "changed";
            }

            @Override
            public Object recordRefund(Object result) {
                return "changed";
            }
        };
        LitemallMetrics.bind(weird);

        Map<String, Object> result = body(0);
        assertSame(result, LitemallMetrics.orderSubmit(result));
        assertSame(result, LitemallMetrics.payNotify(result));
        assertSame(result, LitemallMetrics.refund(result));
    }

    @Test
    public void unbindOtherInstanceKeepsCurrentDelegate() {
        BusinessMetrics other = new BusinessMetrics(new SimpleMeterRegistry());
        LitemallMetrics.bind(metrics);

        LitemallMetrics.unbind(other);

        LitemallMetrics.orderSubmit(body(0));
        assertEquals(1d, count("litemall_order_submit_total", "result", "success"));
    }

    @Test
    public void unbindCurrentInstanceRestoresNoOp() {
        LitemallMetrics.bind(metrics);
        LitemallMetrics.unbind(metrics);

        Map<String, Object> result = body(0);
        assertSame(result, LitemallMetrics.orderSubmit(result));
        assertEquals(0d, count("litemall_order_submit_total", "result", "success"));
    }

    @Test
    public void clearRestoresNoOp() {
        LitemallMetrics.bind(metrics);
        LitemallMetrics.clear();

        LitemallMetrics.rateLimited("global");
        assertEquals(0d, count("litemall_rate_limit_rejected_total", "rule", "global"));
    }

    @Test
    public void bindNullBehavesAsUnbound() {
        LitemallMetrics.bind(metrics);
        LitemallMetrics.bind(null);

        LitemallMetrics.scheduledJob("coupon_expired", true);
        assertEquals(0d, count("litemall_scheduled_job_total", "task", "coupon_expired", "result", "success"));
    }
}
