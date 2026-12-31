package org.linlinjava.litemall.admin.monitor;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.admin.web.AdminMonitorController;
import org.linlinjava.litemall.core.monitor.BusinessMetrics;
import org.linlinjava.litemall.core.monitor.MonitorAlertService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 运行监控接口契约：业务计数器维度、HTTP 聚合与排序上限、P95/P99 分桶聚合、
 * executor 分组、连接池与 Tomcat 线程水位、告警透传、JVM/系统运行时指标聚合，
 * 以及 MeterRegistry 缺失时的全 0 降级结构。
 */
public class AdminMonitorControllerTest {

    private SimpleMeterRegistry registry;
    private AdminMonitorController controller;

    @BeforeEach
    public void setUp() {
        registry = new SimpleMeterRegistry();
        controller = new AdminMonitorController(registry);
    }

    @Test
    public void businessMetricsReflectCounterDimensions() {
        BusinessMetrics metrics = new BusinessMetrics(registry);
        metrics.recordOrderSubmit(errno(0));
        metrics.recordOrderSubmit(errno(702));
        metrics.recordOrderSubmit(errno(502));
        metrics.recordPayNotify(errno(0));
        metrics.recordPayNotify(errno(702));
        metrics.recordRefund(errno(0));
        metrics.recordRefund(errno(0));
        metrics.recordRefund(errno(502));
        metrics.recordOrderTimeoutCancel("success");
        metrics.recordOrderTimeoutCancel("skipped");
        metrics.recordOrderTimeoutCancel("error");
        metrics.recordRateLimited("global");
        metrics.recordRateLimited("sensitive");
        metrics.recordRateLimited("sensitive");
        metrics.recordScheduledJob("order_unconfirm", true);
        metrics.recordScheduledJob("order_comment", false);
        metrics.recordScheduledJob("coupon_expired", true);
        metrics.recordScheduledJob("db_backup", false);

        Map<String, Object> business = mapVal(data().get("business"));
        assertCounts(mapVal(business.get("orderSubmit")),
                "success", 1L, "rejected", 1L, "error", 1L);
        assertCounts(mapVal(business.get("payNotify")), "success", 1L, "fail", 1L);
        assertCounts(mapVal(business.get("refund")), "success", 2L, "fail", 1L);
        // BusinessMetrics 中订单超时取消的 tag key 是 result，取值为 success/skipped/error
        assertCounts(mapVal(business.get("orderTimeoutCancel")),
                "success", 1L, "skipped", 1L, "error", 1L);
        assertCounts(mapVal(business.get("rateLimitRejected")), "global", 1L, "sensitive", 2L);

        List<Map<String, Object>> jobs = listVal(business.get("scheduledJob"));
        assertEquals(4, jobs.size());
        assertJob(jobs.get(0), "order_unconfirm", 1L, 0L);
        assertJob(jobs.get(1), "order_comment", 0L, 1L);
        assertJob(jobs.get(2), "coupon_expired", 1L, 0L);
        assertJob(jobs.get(3), "db_backup", 0L, 1L);
    }

    @Test
    public void httpTimersAggregateAcrossStatusesAndSortByCount() {
        Timer ok = httpTimer("/a", "GET", "200", "SUCCESS");
        ok.record(Duration.ofMillis(10));
        ok.record(Duration.ofMillis(10));
        httpTimer("/a", "GET", "500", "SERVER_ERROR").record(Duration.ofMillis(50));
        Timer notFound = httpTimer("/b", "POST", "404", "CLIENT_ERROR");
        notFound.record(Duration.ofMillis(10));
        notFound.record(Duration.ofMillis(10));
        httpTimer("/c", "GET", "200", "SUCCESS").record(Duration.ofMillis(5));

        Map<String, Object> http = mapVal(data().get("http"));
        assertEquals(6L, longVal(http.get("total")));
        assertEquals(1L, longVal(http.get("errors5xx")));
        assertEquals(2L, longVal(http.get("errors4xx")));
        // 未配置直方图桶的 Timer：分位数无法计算，按契约返回 0
        assertEquals(0.0, doubleVal(http.get("p95Millis")), 0.0);
        assertEquals(0.0, doubleVal(http.get("p99Millis")), 0.0);

        List<Map<String, Object>> byUri = listVal(http.get("byUri"));
        assertEquals(3, byUri.size());
        assertEquals("/a", byUri.get(0).get("uri"));
        assertEquals("GET", byUri.get(0).get("method"));
        assertEquals(3L, longVal(byUri.get(0).get("count")));
        assertEquals(1L, longVal(byUri.get(0).get("errors5xx")));
        assertEquals(23.3, doubleVal(byUri.get(0).get("avgMillis")), 0.0001);
        assertEquals(0.0, doubleVal(byUri.get(0).get("p95Millis")), 0.0);
        assertEquals(0.0, doubleVal(byUri.get(0).get("p99Millis")), 0.0);

        assertEquals("/b", byUri.get(1).get("uri"));
        assertEquals("POST", byUri.get(1).get("method"));
        assertEquals(2L, longVal(byUri.get(1).get("count")));
        assertEquals(0L, longVal(byUri.get(1).get("errors5xx")));
        assertEquals(10.0, doubleVal(byUri.get(1).get("avgMillis")), 0.0001);

        assertEquals("/c", byUri.get(2).get("uri"));
        assertEquals(1L, longVal(byUri.get(2).get("count")));
        assertEquals(5.0, doubleVal(byUri.get(2).get("avgMillis")), 0.0001);
    }

    @Test
    public void httpByUriIsCappedAtTwentyAndSortedDeterministically() {
        for (int i = 0; i < 25; i++) {
            httpTimer(String.format("/u%02d", i), "GET", "200", "SUCCESS")
                    .record(Duration.ofMillis(1));
        }

        Map<String, Object> http = mapVal(data().get("http"));
        assertEquals(25L, longVal(http.get("total")));
        List<Map<String, Object>> byUri = listVal(http.get("byUri"));
        assertEquals(20, byUri.size());
        assertEquals("/u00", byUri.get(0).get("uri"));
        assertEquals("/u19", byUri.get(19).get("uri"));
    }

    @Test
    public void runtimeMetricsAggregateHeapGcAndSystemGauges() {
        registerGauge("process.uptime", 3600.0);
        registerGauge("jvm.memory.used", 100.0, "area", "heap", "id", "eden");
        registerGauge("jvm.memory.used", 250.0, "area", "heap", "id", "old");
        registerGauge("jvm.memory.used", 999.0, "area", "nonheap", "id", "metaspace");
        registerGauge("jvm.memory.max", 500.0, "area", "heap", "id", "eden");
        registerGauge("jvm.memory.max", 1000.0, "area", "heap", "id", "old");
        registerGauge("jvm.threads.live", 20.0);
        registerGauge("jvm.threads.peak", 30.0);
        registerGauge("jvm.threads.daemon", 10.0);
        registerGauge("system.cpu.count", 4.0);
        registerGauge("process.cpu.usage", 0.05);
        registerGauge("system.cpu.usage", 0.10);
        registerGauge("disk.free", 123.0);
        registerGauge("disk.total", 456.0);
        Timer minorGc = Timer.builder("jvm.gc.pause")
                .tags("cause", "G1 Evacuation Pause", "action", "end of minor GC")
                .register(registry);
        minorGc.record(Duration.ofMillis(10));
        minorGc.record(Duration.ofMillis(10));
        Timer majorGc = Timer.builder("jvm.gc.pause")
                .tags("cause", "G1 Evacuation Pause", "action", "end of major GC")
                .register(registry);
        majorGc.record(Duration.ofMillis(2));

        Map<String, Object> data = data();
        assertEquals(3600L, longVal(data.get("uptimeSeconds")));
        assertEquals(350L, longVal(data.get("heapUsedBytes")));
        assertEquals(1500L, longVal(data.get("heapMaxBytes")));
        assertEquals(20L, longVal(data.get("threadsLive")));
        assertEquals(30L, longVal(data.get("threadsPeak")));
        assertEquals(10L, longVal(data.get("threadsDaemon")));
        assertEquals(4L, longVal(data.get("cpuCount")));
        assertEquals(0.05, doubleVal(data.get("processCpuUsage")), 0.000001);
        assertEquals(0.10, doubleVal(data.get("systemCpuUsage")), 0.000001);
        assertEquals(22L, longVal(data.get("gcPauseMillis")));
        assertEquals(3L, longVal(data.get("gcCount")));
        assertEquals(123L, longVal(data.get("diskFreeBytes")));
        assertEquals(456L, longVal(data.get("diskTotalBytes")));
    }

    @Test
    public void heapMaxFallsBackToHeapUsedWhenMissingOrNonPositive() {
        registerGauge("jvm.memory.used", 120.0, "area", "heap", "id", "eden");
        assertEquals(120L, longVal(data().get("heapMaxBytes")));

        SimpleMeterRegistry other = new SimpleMeterRegistry();
        strongGauge(other, "jvm.memory.used", 120.0, "area", "heap", "id", "eden");
        strongGauge(other, "jvm.memory.max", -1.0, "area", "heap", "id", "eden");
        Map<String, Object> negative = dataOf(new AdminMonitorController(other).metrics());
        assertEquals(120L, longVal(negative.get("heapMaxBytes")));
    }

    @Test
    public void executorGaugesAreGroupedByNameAndSortedAscending() {
        registerGauge("executor.active", 3.0, "name", "taskExecutor");
        registerGauge("executor.active", 1.0, "name", "alphaExecutor");
        registerGauge("executor.queued", 0.0, "name", "taskExecutor");
        registerGauge("executor.queued", 5.0, "name", "alphaExecutor");
        registerGauge("executor.pool.size", 6.0, "name", "taskExecutor");
        registerGauge("executor.pool.size", 2.0, "name", "alphaExecutor");
        registerGauge("executor.pool.max", 8.0, "name", "taskExecutor");
        registerGauge("executor.pool.max", 4.0, "name", "alphaExecutor");

        List<Map<String, Object>> executors = listVal(data().get("executors"));
        assertEquals(2, executors.size());
        assertEquals("alphaExecutor", executors.get(0).get("name"));
        assertEquals(1L, longVal(executors.get(0).get("active")));
        assertEquals(5L, longVal(executors.get(0).get("queued")));
        assertEquals(2L, longVal(executors.get(0).get("poolSize")));
        assertEquals(4L, longVal(executors.get(0).get("maxPoolSize")));
        assertEquals("taskExecutor", executors.get(1).get("name"));
        assertEquals(3L, longVal(executors.get(1).get("active")));
        assertEquals(0L, longVal(executors.get(1).get("queued")));
        assertEquals(6L, longVal(executors.get(1).get("poolSize")));
        assertEquals(8L, longVal(executors.get(1).get("maxPoolSize")));
    }

    @Test
    public void httpPercentilesMergeSloBucketsAcrossStatuses() {
        // SLO 桶：10ms / 50ms / 100ms / 500ms
        Timer ok = httpTimerWithSlo("/a", "GET", "200", "SUCCESS");
        for (int i = 0; i < 18; i++) {
            ok.record(Duration.ofMillis(5));
        }
        ok.record(Duration.ofMillis(30));
        ok.record(Duration.ofMillis(80));
        Timer error = httpTimerWithSlo("/a", "GET", "500", "SERVER_ERROR");
        error.record(Duration.ofMillis(5));
        error.record(Duration.ofMillis(5));

        // 合并后累计桶：10ms=20、50ms=21、100ms=22、500ms=22，总数 22
        // P95 rank=20.9 → 50ms；P99 rank=21.78 → 100ms
        Map<String, Object> http = mapVal(data().get("http"));
        assertEquals(22L, longVal(http.get("total")));
        assertEquals(2L, longVal(http.get("errors5xx")), "500 定时器记录了 2 次请求");
        assertEquals(50.0, doubleVal(http.get("p95Millis")), 0.0001);
        assertEquals(100.0, doubleVal(http.get("p99Millis")), 0.0001);

        List<Map<String, Object>> byUri = listVal(http.get("byUri"));
        assertEquals(1, byUri.size());
        assertEquals("/a", byUri.get(0).get("uri"));
        assertEquals(22L, longVal(byUri.get(0).get("count")));
        assertEquals(50.0, doubleVal(byUri.get(0).get("p95Millis")), 0.0001);
        assertEquals(100.0, doubleVal(byUri.get(0).get("p99Millis")), 0.0001);
    }

    @Test
    public void httpPercentileFallsBackToLargestBucketWhenSamplesExceedIt() {
        Timer timer = httpTimerWithSlo("/slow", "GET", "200", "SUCCESS");
        timer.record(Duration.ofMillis(5));
        for (int i = 0; i < 9; i++) {
            timer.record(Duration.ofMillis(600));
        }

        // 累计桶最大只有 1（5ms），总数 10 → P95 rank=9.5 落在所有桶之外，取最大桶上界 500ms
        Map<String, Object> http = mapVal(data().get("http"));
        assertEquals(10L, longVal(http.get("total")));
        assertEquals(500.0, doubleVal(http.get("p95Millis")), 0.0001);
        assertEquals(500.0, doubleVal(http.get("p99Millis")), 0.0001);
    }

    @Test
    public void dbPoolAndTomcatGaugesAreSummedAcrossInstances() {
        registerGauge("jdbc.connections.active", 3.0, "name", "master");
        registerGauge("jdbc.connections.active", 2.0, "name", "slave");
        registerGauge("jdbc.connections.idle", 4.0, "name", "master");
        registerGauge("jdbc.connections.idle", 1.0, "name", "slave");
        registerGauge("jdbc.connections.max", 50.0, "name", "master");
        registerGauge("jdbc.connections.max", 20.0, "name", "slave");
        registerGauge("jdbc.connections.min", 10.0, "name", "master");
        registerGauge("jdbc.connections.min", 5.0, "name", "slave");
        registerGauge("druid.pool.wait_threads", 0.0, "name", "master");
        registerGauge("druid.pool.wait_threads", 1.0, "name", "slave");
        registerGauge("tomcat.threads.busy", 12.0, "name", "http-nio-8080");
        registerGauge("tomcat.threads.current", 20.0, "name", "http-nio-8080");
        registerGauge("tomcat.threads.config.max", 200.0, "name", "http-nio-8080");

        Map<String, Object> data = data();
        Map<String, Object> dbPool = mapVal(data.get("dbPool"));
        assertEquals(5L, longVal(dbPool.get("active")));
        assertEquals(5L, longVal(dbPool.get("idle")));
        assertEquals(70L, longVal(dbPool.get("maxActive")));
        assertEquals(15L, longVal(dbPool.get("minIdle")));
        assertEquals(1L, longVal(dbPool.get("waitThreadCount")));

        Map<String, Object> tomcat = mapVal(data.get("tomcat"));
        assertEquals(12L, longVal(tomcat.get("busyThreads")));
        assertEquals(20L, longVal(tomcat.get("currentThreads")));
        assertEquals(200L, longVal(tomcat.get("maxThreads")));
    }

    @Test
    public void alertsArePassedThroughFromAlertService() {
        MonitorAlertService alertService = new MonitorAlertService(registry);
        alertService.evaluate();
        registerGauge("jdbc.connections.max", 100.0, "name", "master");
        registerGauge("jdbc.connections.active", 90.0, "name", "master");
        alertService.evaluate();

        AdminMonitorController withAlerts = new AdminMonitorController(registry, alertService);
        List<Map<String, Object>> alerts = listVal(dataOf(withAlerts.metrics()).get("alerts"));
        assertEquals(1, alerts.size());
        Map<String, Object> alert = alerts.get(0);
        assertEquals("db_pool_saturation", alert.get("rule"));
        assertEquals("warning", alert.get("severity"));
        assertEquals(0.9, doubleVal(alert.get("value")), 0.0001);
        assertEquals(0.8, doubleVal(alert.get("threshold")), 0.0001);
        assertTrue(longVal(alert.get("since")) > 0L);
        assertTrue(String.valueOf(alert.get("message")).contains("0.90"));

        // 未注入告警服务时返回空数组而不是 null
        assertTrue(listVal(data().get("alerts")).isEmpty());
    }

    @Test
    public void springConstructorWiresRegistryAndAlertService() {
        MonitorAlertService alertService = new MonitorAlertService(registry);
        alertService.evaluate();
        registerGauge("jdbc.connections.max", 100.0, "name", "master");
        registerGauge("jdbc.connections.active", 96.0, "name", "master");
        alertService.evaluate();

        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("meterRegistry", registry);
        beanFactory.addBean("monitorAlertService", alertService);
        AdminMonitorController wired = new AdminMonitorController(
                beanFactory.getBeanProvider(MeterRegistry.class),
                beanFactory.getBeanProvider(MonitorAlertService.class));
        Map<String, Object> data = dataOf(wired.metrics());
        assertEquals(1, listVal(data.get("alerts")).size());
        assertEquals(96L, longVal(mapVal(data.get("dbPool")).get("active")));

        // 两个 provider 都为 null 时仍降级为全 0 结构
        assertZeroStructure(dataOf(new AdminMonitorController(
                (ObjectProvider<MeterRegistry>) null,
                (ObjectProvider<MonitorAlertService>) null).metrics()));
    }

    @Test
    public void emptyRegistryReturnsZeroStructure() {
        assertZeroStructure(data());
    }

    @Test
    public void missingMeterRegistryStillReturnsZeroStructure() {
        ObjectProvider<MeterRegistry> emptyProvider =
                new StaticListableBeanFactory().getBeanProvider(MeterRegistry.class);
        assertZeroStructure(dataOf(new AdminMonitorController(emptyProvider).metrics()));

        AdminMonitorController nullProvider =
                new AdminMonitorController((ObjectProvider<MeterRegistry>) null);
        assertZeroStructure(dataOf(nullProvider.metrics()));

        AdminMonitorController nullRegistry = new AdminMonitorController((MeterRegistry) null);
        assertZeroStructure(dataOf(nullRegistry.metrics()));
    }

    // ---------- 辅助 ----------

    private void registerGauge(String name, double value, String... tags) {
        strongGauge(registry, name, value, tags);
    }

    private static void strongGauge(SimpleMeterRegistry target, String name, double value,
                                    String... tags) {
        final double[] holder = {value};
        Gauge.builder(name, holder, h -> h[0])
                .strongReference(true)
                .tags(tags)
                .register(target);
    }

    private Timer httpTimer(String uri, String method, String status, String outcome) {
        return Timer.builder("http.server.requests")
                .tags("uri", uri, "method", method, "status", status, "outcome", outcome)
                .register(registry);
    }

    /** 带 SLO 直方图桶的 HTTP Timer：与生产 application.yml 的 slo 配置同口径 */
    private Timer httpTimerWithSlo(String uri, String method, String status, String outcome) {
        return Timer.builder("http.server.requests")
                .tags("uri", uri, "method", method, "status", status, "outcome", outcome)
                .serviceLevelObjectives(Duration.ofMillis(10), Duration.ofMillis(50),
                        Duration.ofMillis(100), Duration.ofMillis(500))
                .register(registry);
    }

    private Map<String, Object> data() {
        return dataOf(controller.metrics());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> dataOf(Object response) {
        Map<String, Object> body = (Map<String, Object>) response;
        assertEquals(0, body.get("errno"));
        return (Map<String, Object>) body.get("data");
    }

    private static void assertJob(Map<String, Object> job, String task,
                                  long success, long fail) {
        assertEquals(task, job.get("task"));
        assertEquals(success, longVal(job.get("success")));
        assertEquals(fail, longVal(job.get("fail")));
    }

    private static void assertCounts(Map<String, Object> map, Object... keyValues) {
        for (int i = 0; i < keyValues.length; i += 2) {
            String key = (String) keyValues[i];
            assertEquals(((Number) keyValues[i + 1]).longValue(), longVal(map.get(key)), key);
        }
    }

    private static void assertZeroStructure(Map<String, Object> data) {
        assertTrue(longVal(data.get("serverTime")) > 0L);
        assertEquals(0L, longVal(data.get("uptimeSeconds")));
        assertEquals(0L, longVal(data.get("heapUsedBytes")));
        assertEquals(0L, longVal(data.get("heapMaxBytes")));
        assertEquals(0L, longVal(data.get("threadsLive")));
        assertEquals(0L, longVal(data.get("threadsPeak")));
        assertEquals(0L, longVal(data.get("threadsDaemon")));
        assertEquals(0L, longVal(data.get("cpuCount")));
        assertEquals(0.0, doubleVal(data.get("processCpuUsage")), 0.0);
        assertEquals(0.0, doubleVal(data.get("systemCpuUsage")), 0.0);
        assertEquals(0L, longVal(data.get("gcPauseMillis")));
        assertEquals(0L, longVal(data.get("gcCount")));
        assertEquals(0L, longVal(data.get("diskFreeBytes")));
        assertEquals(0L, longVal(data.get("diskTotalBytes")));

        assertTrue(listVal(data.get("alerts")).isEmpty(), "无告警服务时 alerts 应为空数组");

        Map<String, Object> dbPool = mapVal(data.get("dbPool"));
        assertEquals(0L, longVal(dbPool.get("active")));
        assertEquals(0L, longVal(dbPool.get("idle")));
        assertEquals(0L, longVal(dbPool.get("maxActive")));
        assertEquals(0L, longVal(dbPool.get("minIdle")));
        assertEquals(0L, longVal(dbPool.get("waitThreadCount")));

        Map<String, Object> tomcat = mapVal(data.get("tomcat"));
        assertEquals(0L, longVal(tomcat.get("busyThreads")));
        assertEquals(0L, longVal(tomcat.get("currentThreads")));
        assertEquals(0L, longVal(tomcat.get("maxThreads")));

        Map<String, Object> business = mapVal(data.get("business"));
        assertCounts(mapVal(business.get("orderSubmit")),
                "success", 0L, "rejected", 0L, "error", 0L);
        assertCounts(mapVal(business.get("payNotify")), "success", 0L, "fail", 0L);
        assertCounts(mapVal(business.get("refund")), "success", 0L, "fail", 0L);
        assertCounts(mapVal(business.get("orderTimeoutCancel")),
                "success", 0L, "skipped", 0L, "error", 0L);
        assertCounts(mapVal(business.get("rateLimitRejected")), "global", 0L, "sensitive", 0L);
        List<Map<String, Object>> jobs = listVal(business.get("scheduledJob"));
        assertEquals(4, jobs.size());
        assertJob(jobs.get(0), "order_unconfirm", 0L, 0L);
        assertJob(jobs.get(1), "order_comment", 0L, 0L);
        assertJob(jobs.get(2), "coupon_expired", 0L, 0L);
        assertJob(jobs.get(3), "db_backup", 0L, 0L);

        Map<String, Object> http = mapVal(data.get("http"));
        assertEquals(0L, longVal(http.get("total")));
        assertEquals(0L, longVal(http.get("errors5xx")));
        assertEquals(0L, longVal(http.get("errors4xx")));
        assertEquals(0.0, doubleVal(http.get("p95Millis")), 0.0);
        assertEquals(0.0, doubleVal(http.get("p99Millis")), 0.0);
        assertTrue(listVal(http.get("byUri")).isEmpty());
        assertTrue(listVal(data.get("executors")).isEmpty());

        assertFalse(data.containsKey("delta"), "已移除增量统计，不应再返回 delta 字段");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapVal(Object value) {
        assertNotNull(value);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listVal(Object value) {
        assertNotNull(value);
        return (List<Map<String, Object>>) value;
    }

    private static long longVal(Object value) {
        return ((Number) value).longValue();
    }

    private static double doubleVal(Object value) {
        return ((Number) value).doubleValue();
    }

    private static Map<String, Object> errno(int errno) {
        Map<String, Object> map = new HashMap<String, Object>();
        map.put("errno", errno);
        return map;
    }
}
