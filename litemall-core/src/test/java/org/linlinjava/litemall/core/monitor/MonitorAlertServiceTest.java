package org.linlinjava.litemall.core.monitor;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 应用内告警服务测试：首次评估只记基线、计数类规则增量判定与恢复、水位类规则
 * warning/critical 边界与恢复、去重与日志节流、排序与不可变快照、无注册表降级。
 */
public class MonitorAlertServiceTest {

    private SimpleMeterRegistry registry;
    private MonitorAlertService service;

    @BeforeEach
    public void setUp() {
        registry = new SimpleMeterRegistry();
        service = new MonitorAlertService(registry);
    }

    @Test
    public void firstEvaluateOnlyRecordsBaseline() {
        registry.counter("litemall_pay_notify_total", "result", "fail").increment(5);

        service.evaluate();
        assertTrue(service.alerts().isEmpty(), "首次评估只记基线，不应把历史累计值当成本轮新增");

        service.evaluate();
        assertTrue(service.alerts().isEmpty(), "累计值未变化，不应触发告警");

        registry.counter("litemall_pay_notify_total", "result", "fail").increment();
        service.evaluate();

        List<Map<String, Object>> alerts = service.alerts();
        assertEquals(1, alerts.size());
        Map<String, Object> alert = alerts.get(0);
        assertEquals("pay_notify_fail", alert.get("rule"));
        assertEquals("critical", alert.get("severity"));
        assertEquals(1L, longVal(alert.get("value")), "value 应为本轮增量 1，而不是累计值 6");
        assertEquals(1L, longVal(alert.get("threshold")));
        assertTrue(String.valueOf(alert.get("message")).contains("1"));
        assertTrue(longVal(alert.get("since")) > 0L);
    }

    @Test
    public void counterRulesCoverAllBusinessFailures() {
        service.evaluate();
        registry.counter("litemall_pay_notify_total", "result", "fail").increment(2);
        registry.counter("litemall_refund_total", "result", "fail").increment();
        registry.counter("litemall_order_submit_total", "result", "error").increment();
        registry.counter("litemall_order_timeout_cancel_total", "result", "error").increment();
        registry.counter("litemall_scheduled_job_total", "task", "order_comment", "result", "fail")
                .increment();
        registry.counter("litemall_scheduled_job_total", "task", "db_backup", "result", "fail")
                .increment();

        service.evaluate();
        List<Map<String, Object>> alerts = service.alerts();
        assertEquals(5, alerts.size());
        // critical 在前，同级按 rule 升序
        assertEquals("pay_notify_fail", alerts.get(0).get("rule"));
        assertEquals("critical", alerts.get(0).get("severity"));
        assertEquals(2L, longVal(alerts.get(0).get("value")));
        assertTrue(String.valueOf(alerts.get(0).get("message")).contains("2"));

        assertEquals("scheduled_job_fail", alerts.get(1).get("rule"));
        assertEquals("critical", alerts.get(1).get("severity"));
        assertEquals(2L, longVal(alerts.get(1).get("value")));
        String jobMessage = String.valueOf(alerts.get(1).get("message"));
        assertTrue(jobMessage.contains("order_comment"), jobMessage);
        assertTrue(jobMessage.contains("db_backup"), jobMessage);
        assertTrue(!jobMessage.contains("coupon_expired"), "未失败的任务不应出现在告警文案中");

        assertEquals("order_submit_error", alerts.get(2).get("rule"));
        assertEquals("warning", alerts.get(2).get("severity"));
        assertEquals("order_timeout_cancel_error", alerts.get(3).get("rule"));
        assertEquals("warning", alerts.get(3).get("severity"));
        assertEquals("refund_fail", alerts.get(4).get("rule"));
        assertEquals("warning", alerts.get(4).get("severity"));

        // 计数不再增长 → 全部恢复
        service.evaluate();
        assertTrue(service.alerts().isEmpty());
    }

    @Test
    public void counterAlertKeepsSinceWhileConditionPersists() throws Exception {
        service.evaluate();
        Counter payFail = registry.counter("litemall_pay_notify_total", "result", "fail");
        payFail.increment();
        service.evaluate();
        long since = longVal(service.alerts().get(0).get("since"));

        Thread.sleep(5L);
        payFail.increment();
        service.evaluate();
        List<Map<String, Object>> alerts = service.alerts();
        assertEquals(1, alerts.size(), "同一规则持续满足时只保留一条");
        assertEquals(since, longVal(alerts.get(0).get("since")), "持续满足时必须保留首次触发时间");
        assertEquals(1L, longVal(alerts.get(0).get("value")), "value 应反映最新一轮的增量");
    }

    @Test
    public void rateLimitSpikeFiresAtHundredRejectionsPerWindow() {
        service.evaluate();
        Counter global = registry.counter("litemall_rate_limit_rejected_total", "rule", "global");
        Counter sensitive = registry.counter("litemall_rate_limit_rejected_total", "rule", "sensitive");

        global.increment(60);
        sensitive.increment(39);
        service.evaluate();
        assertTrue(service.alerts().isEmpty(), "本轮 99 次未达阈值 100");

        global.increment(60);
        sensitive.increment(40);
        service.evaluate();
        List<Map<String, Object>> alerts = service.alerts();
        assertEquals(1, alerts.size());
        assertEquals("rate_limit_spike", alerts.get(0).get("rule"));
        assertEquals("warning", alerts.get(0).get("severity"));
        assertEquals(100L, longVal(alerts.get(0).get("value")));
        assertEquals(100L, longVal(alerts.get(0).get("threshold")));
        assertTrue(String.valueOf(alerts.get(0).get("message")).contains("100"));
    }

    @Test
    public void dbPoolSaturationCoversWarningCriticalWaitThreadsAndRecovery() {
        double[] active = gauge("jdbc.connections.active", 0d);
        gauge("jdbc.connections.max", 100d);
        double[] waitThreads = gauge("druid.pool.wait_threads", 0d);
        service.evaluate();
        assertTrue(service.alerts().isEmpty());

        active[0] = 79d;
        service.evaluate();
        assertTrue(service.alerts().isEmpty(), "0.79 未达 0.80 告警线");

        active[0] = 80d;
        service.evaluate();
        Map<String, Object> warning = single("db_pool_saturation");
        assertEquals("warning", warning.get("severity"));
        assertEquals(0.8d, doubleVal(warning.get("value")), 0.0001);
        assertEquals(0.8d, doubleVal(warning.get("threshold")), 0.0001);
        long since = longVal(warning.get("since"));

        active[0] = 95d;
        service.evaluate();
        Map<String, Object> critical = single("db_pool_saturation");
        assertEquals("critical", critical.get("severity"));
        assertEquals(0.95d, doubleVal(critical.get("value")), 0.0001);
        assertEquals(0.95d, doubleVal(critical.get("threshold")), 0.0001);
        assertEquals(since, longVal(critical.get("since")), "升级为 critical 时仍沿用首次触发时间");

        active[0] = 50d;
        waitThreads[0] = 1d;
        service.evaluate();
        Map<String, Object> waiting = single("db_pool_saturation");
        assertEquals("critical", waiting.get("severity"), "存在等待线程时即使使用率低也判 critical");
        assertEquals(0.5d, doubleVal(waiting.get("value")), 0.0001);
        assertTrue(String.valueOf(waiting.get("message")).contains("等待线程 1"));

        waitThreads[0] = 0d;
        service.evaluate();
        assertTrue(service.alerts().isEmpty(), "使用率与等待线程均回落后应恢复");
    }

    @Test
    public void dbPoolRuleSkipsWhenMaxActiveMissingOrNonPositive() {
        gauge("jdbc.connections.active", 10d);
        gauge("jdbc.connections.max", 0d);
        service.evaluate();
        assertTrue(service.alerts().isEmpty());
    }

    @Test
    public void heapHighCoversWarningCriticalDowngradeAndRecovery() {
        double[] used = gauge("jvm.memory.used", 0d, "area", "heap", "id", "eden");
        gauge("jvm.memory.max", 1000d, "area", "heap", "id", "eden");
        gauge("jvm.memory.used", 999999d, "area", "nonheap", "id", "metaspace");
        gauge("jvm.memory.max", 1d, "area", "nonheap", "id", "metaspace");
        service.evaluate();
        assertTrue(service.alerts().isEmpty());

        used[0] = 850d;
        service.evaluate();
        Map<String, Object> warning = single("heap_high");
        assertEquals("warning", warning.get("severity"));
        assertEquals(0.85d, doubleVal(warning.get("value")), 0.0001);
        assertEquals(0.85d, doubleVal(warning.get("threshold")), 0.0001);

        used[0] = 950d;
        service.evaluate();
        Map<String, Object> critical = single("heap_high");
        assertEquals("critical", critical.get("severity"));
        assertEquals(0.95d, doubleVal(critical.get("value")), 0.0001);
        assertEquals(0.95d, doubleVal(critical.get("threshold")), 0.0001);

        used[0] = 900d;
        service.evaluate();
        assertEquals("warning", single("heap_high").get("severity"), "回落到 0.90 应降级为 warning");

        used[0] = 100d;
        service.evaluate();
        assertTrue(service.alerts().isEmpty());
    }

    @Test
    public void diskLowCoversWarningCriticalAndRecovery() {
        double[] free = gauge("disk.free", 30d);
        gauge("disk.total", 100d);
        service.evaluate();
        assertTrue(service.alerts().isEmpty());

        free[0] = 20d;
        service.evaluate();
        Map<String, Object> warning = single("disk_low");
        assertEquals("warning", warning.get("severity"));
        assertEquals(0.2d, doubleVal(warning.get("value")), 0.0001);
        assertEquals(0.2d, doubleVal(warning.get("threshold")), 0.0001);

        free[0] = 10d;
        service.evaluate();
        Map<String, Object> critical = single("disk_low");
        assertEquals("critical", critical.get("severity"));
        assertEquals(0.1d, doubleVal(critical.get("value")), 0.0001);
        assertEquals(0.1d, doubleVal(critical.get("threshold")), 0.0001);

        free[0] = 30d;
        service.evaluate();
        assertTrue(service.alerts().isEmpty());
    }

    @Test
    public void tomcatThreadsHighCoversWarningCriticalAndRecovery() {
        double[] busy = gauge("tomcat.threads.busy", 10d);
        gauge("tomcat.threads.current", 20d);
        gauge("tomcat.threads.config.max", 100d);
        service.evaluate();
        assertTrue(service.alerts().isEmpty());

        busy[0] = 80d;
        service.evaluate();
        Map<String, Object> warning = single("tomcat_threads_high");
        assertEquals("warning", warning.get("severity"));
        assertEquals(0.8d, doubleVal(warning.get("value")), 0.0001);

        busy[0] = 95d;
        service.evaluate();
        Map<String, Object> critical = single("tomcat_threads_high");
        assertEquals("critical", critical.get("severity"));
        assertEquals(0.95d, doubleVal(critical.get("value")), 0.0001);

        busy[0] = 10d;
        service.evaluate();
        assertTrue(service.alerts().isEmpty());
    }

    @Test
    public void logsOnceOnAppearanceAndOnceOnRecovery() {
        Logger logger = (Logger) LoggerFactory.getLogger(MonitorAlertService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.evaluate();
            appender.list.clear();

            double[] active = gauge("jdbc.connections.active", 90d);
            gauge("jdbc.connections.max", 100d);
            service.evaluate();
            service.evaluate();
            service.evaluate();
            assertEquals(1, appender.list.size(), "持续满足时不得每轮刷日志");
            assertEquals(Level.WARN, appender.list.get(0).getLevel());

            active[0] = 10d;
            service.evaluate();
            service.evaluate();
            assertEquals(2, appender.list.size(), "恢复只打一次日志");
            assertEquals(Level.INFO, appender.list.get(1).getLevel());
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    public void criticalAlertLogsAtErrorLevel() {
        Logger logger = (Logger) LoggerFactory.getLogger(MonitorAlertService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.evaluate();
            appender.list.clear();
            registry.counter("litemall_pay_notify_total", "result", "fail").increment();
            service.evaluate();
            assertEquals(1, appender.list.size());
            assertEquals(Level.ERROR, appender.list.get(0).getLevel());
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    public void alertSnapshotIsImmutableWithStableFieldOrder() {
        service.evaluate();
        registry.counter("litemall_pay_notify_total", "result", "fail").increment();
        registry.counter("litemall_refund_total", "result", "fail").increment();
        service.evaluate();

        List<Map<String, Object>> alerts = service.alerts();
        assertEquals(2, alerts.size());
        Map<String, Object> alert = alerts.get(0);
        assertEquals(Arrays.asList("rule", "severity", "message", "value", "threshold", "since"),
                new ArrayList<String>(alert.keySet()));
        assertThrows(UnsupportedOperationException.class, () -> alerts.add(alert));
        assertThrows(UnsupportedOperationException.class, () -> alert.put("rule", "tampered"));
    }

    @Test
    public void missingRegistryIsNoOp() {
        MonitorAlertService nullRegistry = new MonitorAlertService((MeterRegistry) null);
        nullRegistry.evaluate();
        assertTrue(nullRegistry.alerts().isEmpty());

        MonitorAlertService springStyle = new MonitorAlertService(
                new StaticListableBeanFactory().getBeanProvider(MeterRegistry.class));
        springStyle.evaluate();
        assertTrue(springStyle.alerts().isEmpty());
    }

    // ---------- 主动提醒（Webhook 推送） ----------

    @Test
    public void newAlertNotifiesOnceAndPersistingAlertDoesNotRepeat() {
        RecordingNotifier notifier = new RecordingNotifier();
        MonitorAlertService alerted = new MonitorAlertService(registry, notifier);
        double[] active = gauge("jdbc.connections.active", 10d);
        gauge("jdbc.connections.max", 100d);
        alerted.evaluate();
        assertTrue(notifier.messages.isEmpty(), "未达阈值不应推送");

        active[0] = 90d;
        alerted.evaluate();
        assertEquals(1, notifier.messages.size(), "新告警出现应推送一次");
        String message = notifier.messages.get(0);
        assertTrue(message.contains("[告警][warning]"), message);
        assertTrue(message.contains("db_pool_saturation"), message);
        assertTrue(message.contains("0.90"), message);

        alerted.evaluate();
        alerted.evaluate();
        assertEquals(1, notifier.messages.size(), "持续满足时不得重复推送");
    }

    @Test
    public void recoveredAlertNotifiesOnceWithRecoveryMessage() {
        RecordingNotifier notifier = new RecordingNotifier();
        MonitorAlertService alerted = new MonitorAlertService(registry, notifier);
        double[] active = gauge("jdbc.connections.active", 90d);
        gauge("jdbc.connections.max", 100d);
        alerted.evaluate();
        assertEquals(1, notifier.messages.size());

        active[0] = 10d;
        alerted.evaluate();
        assertEquals(2, notifier.messages.size(), "恢复应推送一次");
        String recovery = notifier.messages.get(1);
        assertTrue(recovery.contains("[恢复][warning]"), recovery);
        assertTrue(recovery.contains("告警已恢复"), recovery);
        assertTrue(recovery.contains("db_pool_saturation"), recovery);

        alerted.evaluate();
        assertEquals(2, notifier.messages.size(), "恢复后持续无告警不应再推送");
    }

    @Test
    public void severityChangeDoesNotPushAgain() {
        RecordingNotifier notifier = new RecordingNotifier();
        MonitorAlertService alerted = new MonitorAlertService(registry, notifier);
        double[] active = gauge("jdbc.connections.active", 80d);
        gauge("jdbc.connections.max", 100d);
        alerted.evaluate();
        assertEquals(1, notifier.messages.size(), "warning 首次出现应推送");
        assertTrue(notifier.messages.get(0).contains("[告警][warning]"));

        active[0] = 95d;
        alerted.evaluate();
        assertEquals(1, notifier.messages.size(), "级别由 warning 升为 critical 不重复推送");
        assertEquals("critical", alerted.alerts().get(0).get("severity"));

        active[0] = 85d;
        alerted.evaluate();
        assertEquals(1, notifier.messages.size(), "级别由 critical 降为 warning 不重复推送");

        active[0] = 10d;
        alerted.evaluate();
        assertEquals(2, notifier.messages.size(), "最终恢复仍只推一次恢复文案");
        assertTrue(notifier.messages.get(1).contains("[恢复][warning]"),
                "恢复文案沿用恢复前的级别：" + notifier.messages.get(1));
        assertTrue(alerted.alerts().isEmpty());
    }

    @Test
    public void multipleNewAlertsInOneRoundEachNotifyOnce() {
        RecordingNotifier notifier = new RecordingNotifier();
        MonitorAlertService alerted = new MonitorAlertService(registry, notifier);
        alerted.evaluate();

        registry.counter("litemall_pay_notify_total", "result", "fail").increment();
        registry.counter("litemall_refund_total", "result", "fail").increment();
        alerted.evaluate();

        assertEquals(2, notifier.messages.size(), "同一轮出现 2 条新告警应各推 1 条");
        boolean payNotified = false;
        boolean refundNotified = false;
        for (String message : notifier.messages) {
            if (message.contains("pay_notify_fail")) {
                payNotified = message.contains("[告警][critical]");
            }
            if (message.contains("refund_fail")) {
                refundNotified = message.contains("[告警][warning]");
            }
        }
        assertTrue(payNotified, "应推送 pay_notify_fail critical：" + notifier.messages);
        assertTrue(refundNotified, "应推送 refund_fail warning：" + notifier.messages);
    }

    @Test
    public void nullNotifierAndProviderWireKeepLegacyBehaviour() {
        MonitorAlertService legacy = new MonitorAlertService(registry, (AlertWebhookNotifier) null);
        legacy.evaluate();
        registry.counter("litemall_pay_notify_total", "result", "fail").increment();
        legacy.evaluate();
        assertEquals(1, legacy.alerts().size(), "无推送器时行为与原来一致且不 NPE");
        assertEquals("pay_notify_fail", legacy.alerts().get(0).get("rule"));

        // Spring 装配路径：容器里没有 AlertWebhookNotifier 时退化为不推送
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("meterRegistry", registry);
        MonitorAlertService springStyle = new MonitorAlertService(
                beanFactory.getBeanProvider(MeterRegistry.class),
                beanFactory.getBeanProvider(AlertWebhookNotifier.class));
        springStyle.evaluate();
        assertTrue(springStyle.alerts().isEmpty(), "容器无推送器时评估仍正常执行");
    }

    // ---------- 辅助 ----------

    /** 记录推送文案的测试替身：覆盖 send 即截获所有推送，不发起真实 HTTP 请求 */
    private static final class RecordingNotifier extends AlertWebhookNotifier {
        private final List<String> messages = new ArrayList<String>();

        private RecordingNotifier() {
            super("", "");
        }

        @Override
        public void send(String content) {
            messages.add(content);
        }
    }

    private double[] gauge(String name, double value, String... tags) {
        final double[] holder = {value};
        Gauge.builder(name, holder, h -> h[0])
                .strongReference(true)
                .tags(tags)
                .register(registry);
        return holder;
    }

    private Map<String, Object> single(String rule) {
        List<Map<String, Object>> alerts = service.alerts();
        assertEquals(1, alerts.size(), "期望只有一条告警，实际：" + alerts);
        assertEquals(rule, alerts.get(0).get("rule"));
        return alerts.get(0);
    }

    private static long longVal(Object value) {
        return ((Number) value).longValue();
    }

    private static double doubleVal(Object value) {
        return ((Number) value).doubleValue();
    }
}
