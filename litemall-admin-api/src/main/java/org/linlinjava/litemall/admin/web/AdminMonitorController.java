package org.linlinjava.litemall.admin.web;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.search.Search;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * 管理后台「运行监控」只读指标接口：从 Micrometer MeterRegistry 汇总运行时、业务与 HTTP 指标。
 * <p>
 * 只读、登录即可访问（与 AdminDashbordController 一致，不加 @RequiresPermissions）；
 * MeterRegistry 缺失时降级为全 0 / 空数组结构；不记录日志或敏感信息。
 */
@RestController
@RequestMapping("/admin/monitor")
public class AdminMonitorController {

    private static final int MAX_BY_URI = 20;
    private static final String[] SCHEDULED_TASKS = {
            "order_unconfirm", "order_comment", "coupon_expired", "db_backup"
    };

    private final MeterRegistry registry;

    /** Spring 构造：容器内可能没有 MeterRegistry，取不到时降级为全 0 结构 */
    @Autowired
    public AdminMonitorController(ObjectProvider<MeterRegistry> registryProvider) {
        this(registryProvider == null ? null : registryProvider.getIfAvailable());
    }

    /** 供单测直接注入注册表 */
    public AdminMonitorController(MeterRegistry registry) {
        this.registry = registry;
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
        data.put("business", businessMetrics());
        data.put("http", httpMetrics());
        data.put("executors", executorMetrics());
        return ResponseUtil.ok(data);
    }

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
        long total = 0L;
        long errors4xx = 0L;
        long errors5xx = 0L;
        Map<String, HttpGroup> groups = new LinkedHashMap<String, HttpGroup>();

        for (Timer timer : timers("http.server.requests")) {
            long count = timer.count();
            String status = timer.getId().getTag("status");
            String uri = tagOrEmpty(timer, "uri");
            String method = tagOrEmpty(timer, "method");
            boolean is5xx = status != null && status.startsWith("5");
            boolean is4xx = status != null && status.startsWith("4");

            total += count;
            if (is5xx) {
                errors5xx += count;
            }
            if (is4xx) {
                errors4xx += count;
            }
            if (count <= 0) {
                continue;
            }

            String key = uri + '\u0000' + method;
            HttpGroup group = groups.get(key);
            if (group == null) {
                group = new HttpGroup(uri, method);
                groups.put(key, group);
            }
            group.count += count;
            group.errors5xx += is5xx ? count : 0L;
            group.totalTimeMs += timer.totalTime(TimeUnit.MILLISECONDS);
        }

        List<HttpGroup> sorted = new ArrayList<HttpGroup>(groups.values());
        sorted.sort(Comparator.comparingLong((HttpGroup g) -> g.count).reversed()
                .thenComparing((HttpGroup g) -> g.uri)
                .thenComparing((HttpGroup g) -> g.method));

        List<Map<String, Object>> byUri = new ArrayList<Map<String, Object>>();
        for (HttpGroup group : sorted) {
            if (byUri.size() >= MAX_BY_URI) {
                break;
            }
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("uri", group.uri);
            item.put("method", group.method);
            item.put("count", group.count);
            item.put("errors5xx", group.errors5xx);
            double avgMillis = group.totalTimeMs / group.count;
            item.put("avgMillis", Math.round(avgMillis * 10.0) / 10.0);
            byUri.add(item);
        }

        Map<String, Object> http = new LinkedHashMap<String, Object>();
        http.put("total", total);
        http.put("errors5xx", errors5xx);
        http.put("errors4xx", errors4xx);
        http.put("byUri", byUri);
        return http;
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

    private static String tagOrEmpty(Timer timer, String key) {
        String value = timer.getId().getTag(key);
        return value == null ? "" : value;
    }

    private static final class HttpGroup {
        private final String uri;
        private final String method;
        private long count;
        private long errors5xx;
        private double totalTimeMs;

        private HttpGroup(String uri, String method) {
            this.uri = uri;
            this.method = method;
        }
    }
}
