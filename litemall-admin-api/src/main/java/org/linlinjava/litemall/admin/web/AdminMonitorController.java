package org.linlinjava.litemall.admin.web;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.search.Search;
import org.linlinjava.litemall.core.monitor.MonitorAlertService;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * 管理后台「运行监控」只读指标接口：从 Micrometer MeterRegistry 汇总运行时、业务与 HTTP 指标，
 * 并透出应用内告警（{@link MonitorAlertService}）、Druid 连接池水位与 Tomcat 线程水位。
 * <p>
 * 鉴权：Shiro 全局过滤链对 /admin/** 强制登录（除登录/验证码白名单），本接口只读、不接收任何
 * 请求参数、不返回敏感字段，因此与 AdminDashbordController 一致不加 @RequiresPermissions；
 * 无入参即无注入面，也无越权对象（聚合的是全局指标而非某个用户的数据）。
 * MeterRegistry / 告警服务缺失时降级为全 0 / 空数组结构；不记录日志或敏感信息。
 */
@RestController
@RequestMapping("/admin/monitor")
public class AdminMonitorController {

    private static final String[] SCHEDULED_TASKS = {
            "order_unconfirm", "order_comment", "coupon_expired", "db_backup"
    };

    private final MeterRegistry registry;
    private final MonitorAlertService alertService;

    /** Spring 构造：容器内可能没有 MeterRegistry / 告警服务，取不到时降级为全 0 结构与空告警 */
    @Autowired
    public AdminMonitorController(ObjectProvider<MeterRegistry> registryProvider,
                                  ObjectProvider<MonitorAlertService> alertServiceProvider) {
        this(registryProvider == null ? null : registryProvider.getIfAvailable(),
                alertServiceProvider == null ? null : alertServiceProvider.getIfAvailable());
    }

    /** 兼容既有装配与单测：仅注入注册表 */
    public AdminMonitorController(ObjectProvider<MeterRegistry> registryProvider) {
        this(registryProvider == null ? null : registryProvider.getIfAvailable(), null);
    }

    /** 供单测直接注入注册表 */
    public AdminMonitorController(MeterRegistry registry) {
        this(registry, null);
    }

    /** 供单测注入注册表与告警服务 */
    public AdminMonitorController(MeterRegistry registry, MonitorAlertService alertService) {
        this.registry = registry;
        this.alertService = alertService;
    }

    @GetMapping("/metrics")
    public Object metrics() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("serverTime", System.currentTimeMillis());

        long heapUsed = sumGauges("jvm.memory.used", "heap");
        long heapMax = sumGauges("jvm.memory.max", "heap");
        data.put("uptimeSeconds", Math.round(gauge("process.uptime")));
        data.put("heapUsedBytes", heapUsed);
        data.put("heapMaxBytes", heapMax > 0 ? heapMax : heapUsed);
        data.put("threadsLive", Math.round(gauge("jvm.threads.live")));
        data.put("threadsPeak", Math.round(gauge("jvm.threads.peak")));
        data.put("threadsDaemon", Math.round(gauge("jvm.threads.daemon")));
        data.put("cpuCount", Math.round(gauge("system.cpu.count")));
        data.put("processCpuUsage", gauge("process.cpu.usage"));
        data.put("systemCpuUsage", gauge("system.cpu.usage"));

        long gcPauseMillis = 0L;
        long gcCount = 0L;
        for (Timer timer : timers("jvm.gc.pause")) {
            gcPauseMillis += Math.round(timer.totalTime(TimeUnit.MILLISECONDS));
            gcCount += timer.count();
        }
        data.put("gcPauseMillis", gcPauseMillis);
        data.put("gcCount", gcCount);
        data.put("diskFreeBytes", Math.round(gauge("disk.free")));
        data.put("diskTotalBytes", Math.round(gauge("disk.total")));
        data.put("alerts", alertMetrics());
        data.put("dbPool", dbPoolMetrics());
        data.put("tomcat", tomcatMetrics());
        data.put("business", businessMetrics());
        data.put("http", httpMetrics());
        data.put("executors", executorMetrics());
        return ResponseUtil.ok(data);
    }

    /** 应用内告警（由 MonitorAlertService 每分钟评估）；服务缺失返回空数组 */
    private List<Map<String, Object>> alertMetrics() {
        if (alertService == null) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> alerts = alertService.alerts();
        return alerts == null ? Collections.<Map<String, Object>>emptyList() : alerts;
    }

    /** Druid 连接池水位：按同名 gauge 跨池求和（无指标时全 0） */
    private Map<String, Object> dbPoolMetrics() {
        Map<String, Object> pool = new LinkedHashMap<String, Object>();
        pool.put("active", sumAllGauges("jdbc.connections.active"));
        pool.put("idle", sumAllGauges("jdbc.connections.idle"));
        pool.put("maxActive", sumAllGauges("jdbc.connections.max"));
        pool.put("minIdle", sumAllGauges("jdbc.connections.min"));
        pool.put("waitThreadCount", sumAllGauges("druid.pool.wait_threads"));
        return pool;
    }

    /** Tomcat 线程水位：需 server.tomcat.mbeanregistry.enabled=true 才会产出（无指标时全 0） */
    private Map<String, Object> tomcatMetrics() {
        Map<String, Object> tomcat = new LinkedHashMap<String, Object>();
        tomcat.put("busyThreads", sumAllGauges("tomcat.threads.busy"));
        tomcat.put("currentThreads", sumAllGauges("tomcat.threads.current"));
        tomcat.put("maxThreads", sumAllGauges("tomcat.threads.config.max"));
        return tomcat;
    }

    // 仅读取 Micrometer 计数器快照做只读展示：不接收、不处理任何外部回调报文（无验签需求），
    // 键名 payNotify 指的是计数器维度而不是回调入口
    private Map<String, Object> businessMetrics() {
        Map<String, Object> business = new LinkedHashMap<String, Object>();
        business.put("orderSubmit", resultCounts(
                "litemall_order_submit_total", "result", "success", "rejected", "error"));
        business.put("payNotify", resultCounts(
                "litemall_pay_notify_total", "result", "success", "fail"));
        business.put("refund", resultCounts(
                "litemall_refund_total", "result", "success", "fail"));
        // BusinessMetrics 中订单超时取消的 tag key 为 result（并非 outcome），取值为 success/skipped/error
        business.put("orderTimeoutCancel", resultCounts(
                "litemall_order_timeout_cancel_total", "result", "success", "skipped", "error"));
        business.put("rateLimitRejected", resultCounts(
                "litemall_rate_limit_rejected_total", "rule", "global", "sensitive"));

        List<Map<String, Object>> scheduledJobs = new ArrayList<Map<String, Object>>();
        for (String task : SCHEDULED_TASKS) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("task", task);
            item.put("success", counter("litemall_scheduled_job_total",
                    "task", task, "result", "success"));
            item.put("fail", counter("litemall_scheduled_job_total",
                    "task", task, "result", "fail"));
            scheduledJobs.add(item);
        }
        business.put("scheduledJob", scheduledJobs);
        return business;
    }

    private Map<String, Object> httpMetrics() {
        return HttpMetricsAggregator.aggregate(timers("http.server.requests"));
    }

    private List<Map<String, Object>> executorMetrics() {
        Map<String, long[]> byName = new TreeMap<String, long[]>();
        collectExecutor(byName, "executor.active", 0);
        collectExecutor(byName, "executor.queued", 1);
        collectExecutor(byName, "executor.pool.size", 2);
        collectExecutor(byName, "executor.pool.max", 3);

        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, long[]> entry : byName.entrySet()) {
            long[] values = entry.getValue();
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("name", entry.getKey());
            item.put("active", values[0]);
            item.put("queued", values[1]);
            item.put("poolSize", values[2]);
            item.put("maxPoolSize", values[3]);
            list.add(item);
        }
        return list;
    }

    private void collectExecutor(Map<String, long[]> byName, String metric, int index) {
        if (registry == null) {
            return;
        }
        // 遍历的是 Micrometer 已注册的 gauge 集合（数量由线程池实例数决定，有界），不是数据库列表查询
        for (Gauge gauge : registry.find(metric).gauges()) {
            String name = gauge.getId().getTag("name");
            if (name == null) {
                continue;
            }
            long[] values = byName.get(name);
            if (values == null) {
                values = new long[4];
                byName.put(name, values);
            }
            values[index] = Math.round(safeValue(gauge));
        }
    }

    private Map<String, Long> resultCounts(String name, String tagKey, String... values) {
        Map<String, Long> counts = new LinkedHashMap<String, Long>();
        for (String value : values) {
            counts.put(value, counter(name, tagKey, value));
        }
        return counts;
    }

    private long counter(String name, String... tags) {
        if (registry == null) {
            return 0L;
        }
        Counter counter = find(name, tags).counter();
        return counter == null ? 0L : Math.round(counter.count());
    }

    private double gauge(String name, String... tags) {
        if (registry == null) {
            return 0d;
        }
        Gauge gauge = find(name, tags).gauge();
        return gauge == null ? 0d : safeValue(gauge);
    }

    private long sumGauges(String name, String area) {
        if (registry == null) {
            return 0L;
        }
        double sum = 0d;
        for (Gauge gauge : registry.find(name).tag("area", area).gauges()) {
            sum += safeValue(gauge);
        }
        return Math.round(sum);
    }

    /** 按指标名对所有同名 gauge 求和（不区分 tag），用于跨连接池 / 跨线程池聚合 */
    private long sumAllGauges(String name) {
        if (registry == null) {
            return 0L;
        }
        double sum = 0d;
        for (Gauge gauge : registry.find(name).gauges()) {
            sum += safeValue(gauge);
        }
        return Math.round(sum);
    }

    private Collection<Timer> timers(String name) {
        if (registry == null) {
            return Collections.emptyList();
        }
        return registry.find(name).timers();
    }

    private Search find(String name, String... tags) {
        Search search = registry.find(name);
        return tags.length == 0 ? search : search.tags(tags);
    }

    private static double safeValue(Gauge gauge) {
        Double value = gauge.value();
        if (value == null || value.isNaN() || value.isInfinite()) {
            return 0d;
        }
        return value;
    }
}
