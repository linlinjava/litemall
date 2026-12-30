package org.linlinjava.litemall.allinone;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheus.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.monitor.BusinessMetrics;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 业务指标 Spring 装配验收（all-in-one 生产形态，H2 替库）：
 * 1) 容器里存在 BusinessMetrics bean，且注入的是真实 MeterRegistry（非 no-op 分支）；
 * 2) 启动后 /actuator/prometheus 抓取输出已包含六个业务指标族及其零值序列；
 * 3) 经 bean 记录事件后，抓取用的 Prometheus 注册器能看到计数变化（证明装配真正贯通）。
 */
@H2SpringBootTest
@TestPropertySource(properties = "management.metrics.export.prometheus.enabled=true")
public class BusinessMetricsSpringWiringTest {

    private static final String[] METRIC_NAMES = {
            "litemall_order_submit_total",
            "litemall_pay_notify_total",
            "litemall_refund_total",
            "litemall_order_timeout_cancel_total",
            "litemall_rate_limit_rejected_total",
            "litemall_scheduled_job_total"
    };

    @Autowired
    private ApplicationContext context;

    @Autowired
    private PrometheusMeterRegistry prometheusMeterRegistry;

    @Test
    public void businessMetricsBeanIsWiredWithRealRegistry() {
        BusinessMetrics metrics = context.getBean(BusinessMetrics.class);
        assertNotNull(metrics, "BusinessMetrics 应作为 @Component 被扫描装配");

        Object registry = ReflectionTestUtils.getField(metrics, "registry");
        assertNotNull(registry,
                "BusinessMetrics.registry 不得为 null（否则全部埋点静默 no-op，指标永远为空）");
        assertTrue(registry instanceof MeterRegistry,
                "注入的必须是真实 MeterRegistry，实际: " + (registry == null ? "null" : registry.getClass().getName()));
    }

    @Test
    public void scrapeContainsSixMetricFamiliesAtStartup() {
        String scrape = prometheusMeterRegistry.scrape();

        for (String name : METRIC_NAMES) {
            assertTrue(scrape.contains(name), "启动抓取输出缺少业务指标族: " + name);
        }

        // 未发生业务事件的序列应以 0 存在（抓取端点可见）
        assertSeriesZero("litemall_order_submit_total", "result", "success");
        assertSeriesZero("litemall_order_submit_total", "result", "rejected");
        assertSeriesZero("litemall_order_submit_total", "result", "error");
        assertSeriesZero("litemall_pay_notify_total", "result", "success");
        assertSeriesZero("litemall_pay_notify_total", "result", "fail");
        assertSeriesZero("litemall_refund_total", "result", "success");
        assertSeriesZero("litemall_refund_total", "result", "fail");
        assertSeriesZero("litemall_order_timeout_cancel_total", "result", "success");
        assertSeriesZero("litemall_order_timeout_cancel_total", "result", "skipped");
        assertSeriesZero("litemall_order_timeout_cancel_total", "result", "error");
        assertSeriesZero("litemall_rate_limit_rejected_total", "rule", "global");
        assertSeriesZero("litemall_rate_limit_rejected_total", "rule", "sensitive");
        assertSeriesZero("litemall_scheduled_job_total", "task", "order_unconfirm", "result", "success");
        assertSeriesZero("litemall_scheduled_job_total", "task", "order_comment", "result", "success");
        assertSeriesZero("litemall_scheduled_job_total", "task", "db_backup", "result", "success");

        // coupon_expired 由启动即跑一次的定时任务触发（fixedDelay 无 initialDelay），
        // 只断言序列存在且取值合法，不断言必须为 0
        Counter couponExpired = prometheusMeterRegistry.find("litemall_scheduled_job_total")
                .tag("task", "coupon_expired").tag("result", "success").counter();
        assertNotNull(couponExpired, "coupon_expired/success 序列应存在");
        assertTrue(couponExpired.count() >= 0d);
    }

    private void assertSeriesZero(String name, String... tags) {
        Counter counter = prometheusMeterRegistry.find(name).tags(tags).counter();
        assertNotNull(counter, "抓取注册器缺少零值序列: " + name + " " + java.util.Arrays.toString(tags));
        assertEquals(0d, counter.count(), "未发生事件时计数应为 0: " + name);
    }

    @Test
    public void beanRecordingFlowsIntoPrometheusScrape() {
        BusinessMetrics metrics = context.getBean(BusinessMetrics.class);
        Counter before = prometheusMeterRegistry.find("litemall_order_submit_total")
                .tag("result", "rejected").counter();
        assertNotNull(before);
        double start = before.count();

        Map<String, Object> rejected = new LinkedHashMap<String, Object>();
        rejected.put("errno", 501);
        metrics.recordOrderSubmit(rejected);

        Counter after = prometheusMeterRegistry.find("litemall_order_submit_total")
                .tag("result", "rejected").counter();
        assertNotNull(after);
        assertEquals(start + 1d, after.count(), "经 bean 记录后应出现在 Prometheus 抓取注册器");

        String scrape = prometheusMeterRegistry.scrape();
        assertTrue(scrape.contains("litemall_order_submit_total"), "抓取文本应含业务指标");
    }
}
