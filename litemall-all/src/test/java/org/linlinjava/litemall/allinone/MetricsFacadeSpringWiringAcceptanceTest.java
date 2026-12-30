package org.linlinjava.litemall.allinone;

import io.micrometer.core.instrument.Counter;
import io.micrometer.prometheus.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.monitor.BusinessMetrics;
import org.linlinjava.litemall.core.monitor.LitemallMetrics;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * QA 独立验收：生产装配形态（all-in-one + H2）下，静态门面确实接到容器里的
 * {@link BusinessMetrics}，并经它落到 Prometheus 注册器。
 * <p>
 * 说明：本类通过额外的 {@code litemall.qa.metrics-facade-context} 属性拥有独立缓存上下文，
 * 避免与共享同一 H2 上下文的其它测试类互相影响（它们的“未发生事件时计数为 0”断言依赖上下文独占）。
 * 容器销毁后门面恢复 no-op 的验证放在 litemall-core 的
 * {@code MetricsFacadeLifecycleAcceptanceTest#springContainerBindsOnPostConstructAndUnbindsOnPreDestroy}。
 */
@H2SpringBootTest
@TestPropertySource(properties = {
        "management.metrics.export.prometheus.enabled=true",
        "litemall.qa.metrics-facade-context=isolated"
})
public class MetricsFacadeSpringWiringAcceptanceTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private PrometheusMeterRegistry prometheusMeterRegistry;

    private double prometheusCount(String name, String... tags) {
        Counter counter = prometheusMeterRegistry.find(name).tags(tags).counter();
        return counter == null ? -1d : counter.count();
    }

    private static Map<String, Object> body(int errno) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("errno", errno);
        map.put("errmsg", "msg");
        return map;
    }

    @Test
    public void facadeDelegatesToTheContainerManagedBean() {
        BusinessMetrics bean = context.getBean(BusinessMetrics.class);
        assertNotNull(bean);
        assertSame(bean, ReflectionTestUtils.getField(LitemallMetrics.class, "delegate"),
                "容器启动后门面委托必须就是容器里那个 BusinessMetrics，而不是 null 或别的实例");
    }

    @Test
    public void facadeOrderSubmitSuccessIncrementsPrometheusSeries() {
        double before = prometheusCount("litemall_order_submit_total", "result", "success");
        assertTrue(before >= 0d, "启动时应已预注册 litemall_order_submit_total{result=success}");

        Map<String, Object> ok = body(0);
        assertSame(ok, LitemallMetrics.orderSubmit(ok), "门面必须原样返回传入引用");

        assertEquals(before + 1d,
                prometheusCount("litemall_order_submit_total", "result", "success"),
                "经门面下单成功应让 Prometheus 计数 +1（证明门面真的接通）");
        assertTrue(prometheusMeterRegistry.scrape().contains("litemall_order_submit_total"),
                "抓取文本应包含业务指标");
    }

    @Test
    public void facadeAllSixEventsFlowIntoPrometheus() {
        double submitRejectedBefore = prometheusCount("litemall_order_submit_total", "result", "rejected");
        double payFailBefore = prometheusCount("litemall_pay_notify_total", "result", "fail");
        double refundSuccessBefore = prometheusCount("litemall_refund_total", "result", "success");
        double timeoutSkippedBefore = prometheusCount("litemall_order_timeout_cancel_total", "result", "skipped");
        double rateSensitiveBefore = prometheusCount("litemall_rate_limit_rejected_total", "rule", "sensitive");
        double jobBefore = prometheusCount("litemall_scheduled_job_total", "task", "order_comment", "result", "fail");

        LitemallMetrics.orderSubmit(body(501));
        LitemallMetrics.payNotify(body(502));
        LitemallMetrics.refund(body(0));
        LitemallMetrics.orderTimeoutCancel("skipped");
        LitemallMetrics.rateLimited("sensitive");
        LitemallMetrics.scheduledJob("order_comment", false);

        assertEquals(submitRejectedBefore + 1d,
                prometheusCount("litemall_order_submit_total", "result", "rejected"));
        assertEquals(payFailBefore + 1d, prometheusCount("litemall_pay_notify_total", "result", "fail"));
        assertEquals(refundSuccessBefore + 1d, prometheusCount("litemall_refund_total", "result", "success"));
        assertEquals(timeoutSkippedBefore + 1d,
                prometheusCount("litemall_order_timeout_cancel_total", "result", "skipped"));
        assertEquals(rateSensitiveBefore + 1d,
                prometheusCount("litemall_rate_limit_rejected_total", "rule", "sensitive"));
        assertEquals(jobBefore + 1d,
                prometheusCount("litemall_scheduled_job_total", "task", "order_comment", "result", "fail"));
    }
}
