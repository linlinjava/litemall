package org.linlinjava.litemall.core.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 告警规则评估器：只负责「按 Micrometer 指标算出当前满足的告警候选」，
 * 不负责去重、首次触发时间与日志（这些由 {@link MonitorAlertService} 处理）。
 *
 * <p>规则清单（severity 仅 critical / warning）：
 * <pre>
 * pay_notify_fail               critical  支付回调失败增量 >= 1
 * refund_fail                   warning   退款失败增量 >= 1
 * order_submit_error            warning   下单系统错误增量 >= 1
 * order_timeout_cancel_error    warning   订单超时取消失败增量 >= 1
 * scheduled_job_fail            critical  定时任务失败增量 >= 1（文案列出失败任务）
 * rate_limit_spike              warning   限流拒绝增量 >= 100 次/分钟
 * db_pool_saturation            使用率 >=0.80 warning；>=0.95 或有等待线程 critical
 * heap_high                     堆使用率 >=0.85 warning；>=0.95 critical
 * disk_low                      磁盘剩余比例 <=0.20 warning；<=0.10 critical
 * tomcat_threads_high           线程使用率 >=0.80 warning；>=0.95 critical
 * </pre>
 *
 * <p>计数类规则用相邻两次评估的累计值差值判断，首次评估只记基线不触发告警。
 */
final class MonitorAlertEvaluator {

    private static final String[] SCHEDULED_TASKS = {
            "order_unconfirm", "order_comment", "coupon_expired", "db_backup"
    };
    private static final long RATE_LIMIT_THRESHOLD = 100L;
    private static final double DB_POOL_WARN = 0.80d;
    private static final double DB_POOL_CRITICAL = 0.95d;
    private static final double HEAP_WARN = 0.85d;
    private static final double HEAP_CRITICAL = 0.95d;
    private static final double DISK_WARN = 0.20d;
    private static final double DISK_CRITICAL = 0.10d;
    private static final double TOMCAT_WARN = 0.80d;
    private static final double TOMCAT_CRITICAL = 0.95d;

    private final MeterRegistry registry;
    /** 计数类规则的上一轮累计值，key 为规则（或「规则:任务」）键 */
    private final Map<String, Long> lastCounts = new HashMap<String, Long>();
    /** 是否已采集过基线：首次评估只记基线，不触发计数类告警 */
    private boolean baselineReady;

    MonitorAlertEvaluator(MeterRegistry registry) {
        this.registry = registry;
    }

    /** 评估一轮，返回当前满足条件的告警候选（key = rule） */
    Map<String, AlertCandidate> evaluate() {
        Map<String, AlertCandidate> candidates = new LinkedHashMap<String, AlertCandidate>();
        evaluateCounters(candidates);
        evaluateDbPool(candidates);
        evaluateHeap(candidates);
        evaluateDisk(candidates);
        evaluateTomcatThreads(candidates);
        return candidates;
    }

    // ---------- 计数类规则 ----------

    private void evaluateCounters(Map<String, AlertCandidate> candidates) {
        long payNotifyFail = counterSum("litemall_pay_notify_total", "result", "fail");
        long refundFail = counterSum("litemall_refund_total", "result", "fail");
        long submitError = counterSum("litemall_order_submit_total", "result", "error");
        long timeoutCancelError = counterSum("litemall_order_timeout_cancel_total", "result", "error");
        long rateLimited = counterSum("litemall_rate_limit_rejected_total");

        long payDelta = consumeDelta("pay_notify_fail", payNotifyFail);
        long refundDelta = consumeDelta("refund_fail", refundFail);
        long submitDelta = consumeDelta("order_submit_error", submitError);
        long timeoutDelta = consumeDelta("order_timeout_cancel_error", timeoutCancelError);
        long rateDelta = consumeDelta("rate_limit_spike", rateLimited);

        long jobDelta = 0L;
        List<String> failedTasks = new ArrayList<String>();
        for (String task : SCHEDULED_TASKS) {
            long current = counterSum("litemall_scheduled_job_total", "task", task, "result", "fail");
            long delta = consumeDelta("scheduled_job_fail:" + task, current);
            if (delta > 0L) {
                jobDelta += delta;
                failedTasks.add(task);
            }
        }

        if (!baselineReady) {
            // 首次评估只记录基线：否则会把进程启动前的历史累计值当成一轮内的新增失败
            baselineReady = true;
            return;
        }
        // 以下只读取 Micrometer 计数器做阈值判断，不接收也不处理外部回调报文（无验签需求）
        if (payDelta > 0L) {
            candidates.put("pay_notify_fail", critical("pay_notify_fail",
                    "支付回调失败 " + payDelta + " 次", payDelta, 1L));
        }
        if (refundDelta > 0L) {
            candidates.put("refund_fail", warning("refund_fail",
                    "退款失败 " + refundDelta + " 次", refundDelta, 1L));
        }
        if (submitDelta > 0L) {
            candidates.put("order_submit_error", warning("order_submit_error",
                    "下单系统错误 " + submitDelta + " 次", submitDelta, 1L));
        }
        if (timeoutDelta > 0L) {
            candidates.put("order_timeout_cancel_error", warning("order_timeout_cancel_error",
                    "订单超时取消失败 " + timeoutDelta + " 次", timeoutDelta, 1L));
        }
        if (jobDelta > 0L) {
            candidates.put("scheduled_job_fail", critical("scheduled_job_fail",
                    "定时任务失败 " + jobDelta + " 次：" + join(failedTasks), jobDelta, 1L));
        }
        if (rateDelta >= RATE_LIMIT_THRESHOLD) {
            candidates.put("rate_limit_spike", warning("rate_limit_spike",
                    "限流拒绝 " + rateDelta + " 次（阈值 " + RATE_LIMIT_THRESHOLD + " 次/分钟）",
                    rateDelta, RATE_LIMIT_THRESHOLD));
        }
    }

    /** 计算本轮增量并更新基线；计数器被重置（增量<0）时按 0 处理 */
    private long consumeDelta(String key, long current) {
        Long last = lastCounts.get(key);
        lastCounts.put(key, current);
        if (last == null) {
            return 0L;
        }
        long delta = current - last;
        return delta > 0L ? delta : 0L;
    }

    // ---------- 水位类规则 ----------

    private void evaluateDbPool(Map<String, AlertCandidate> candidates) {
        double maxActive = sumGauges("jdbc.connections.max");
        if (maxActive <= 0d) {
            return;
        }
        double active = sumGauges("jdbc.connections.active");
        double waitThreads = sumGauges("druid.pool.wait_threads");
        double usage = active / maxActive;
        double value = round2(usage);
        String detail = "数据库连接池使用率 " + fmt2(value) + "（活跃 " + Math.round(active) + "/"
                + Math.round(maxActive) + "，等待线程 " + Math.round(waitThreads) + "）";
        if (usage >= DB_POOL_CRITICAL || waitThreads > 0d) {
            candidates.put("db_pool_saturation",
                    critical("db_pool_saturation", detail, value, DB_POOL_CRITICAL));
        } else if (usage >= DB_POOL_WARN) {
            candidates.put("db_pool_saturation",
                    warning("db_pool_saturation", detail, value, DB_POOL_WARN));
        }
    }

    private void evaluateHeap(Map<String, AlertCandidate> candidates) {
        double heapMax = sumGauges("jvm.memory.max", "area", "heap");
        if (heapMax <= 0d) {
            return;
        }
        double heapUsed = sumGauges("jvm.memory.used", "area", "heap");
        double ratio = heapUsed / heapMax;
        double value = round2(ratio);
        String detail = "JVM 堆内存使用率 " + fmt2(value) + "（已用 " + toMb(heapUsed) + " MB / 上限 "
                + toMb(heapMax) + " MB）";
        if (ratio >= HEAP_CRITICAL) {
            candidates.put("heap_high", critical("heap_high", detail, value, HEAP_CRITICAL));
        } else if (ratio >= HEAP_WARN) {
            candidates.put("heap_high", warning("heap_high", detail, value, HEAP_WARN));
        }
    }

    private void evaluateDisk(Map<String, AlertCandidate> candidates) {
        double diskTotal = sumGauges("disk.total");
        if (diskTotal <= 0d) {
            return;
        }
        double diskFree = sumGauges("disk.free");
        double ratio = diskFree / diskTotal;
        double value = round2(ratio);
        String detail = "磁盘剩余空间比例 " + fmt2(value) + "（可用 " + toGb(diskFree) + " GB / 总计 "
                + toGb(diskTotal) + " GB）";
        if (ratio <= DISK_CRITICAL) {
            candidates.put("disk_low", critical("disk_low", detail, value, DISK_CRITICAL));
        } else if (ratio <= DISK_WARN) {
            candidates.put("disk_low", warning("disk_low", detail, value, DISK_WARN));
        }
    }

    private void evaluateTomcatThreads(Map<String, AlertCandidate> candidates) {
        double maxThreads = sumGauges("tomcat.threads.config.max");
        if (maxThreads <= 0d) {
            return;
        }
        double busy = sumGauges("tomcat.threads.busy");
        double ratio = busy / maxThreads;
        double value = round2(ratio);
        String detail = "Tomcat 工作线程使用率 " + fmt2(value) + "（忙碌 " + Math.round(busy) + "/"
                + Math.round(maxThreads) + "）";
        if (ratio >= TOMCAT_CRITICAL) {
            candidates.put("tomcat_threads_high",
                    critical("tomcat_threads_high", detail, value, TOMCAT_CRITICAL));
        } else if (ratio >= TOMCAT_WARN) {
            candidates.put("tomcat_threads_high",
                    warning("tomcat_threads_high", detail, value, TOMCAT_WARN));
        }
    }

    // ---------- 指标读取与格式化 ----------

    private long counterSum(String name, String... tags) {
        double sum = 0d;
        for (Counter counter : search(name, tags).counters()) {
            sum += counter.count();
        }
        return Math.round(sum);
    }

    private double sumGauges(String name, String... tags) {
        double sum = 0d;
        // 遍历的是 Micrometer 已注册的 gauge（指标基数固定，有界），不是数据库列表查询
        for (Gauge gauge : search(name, tags).gauges()) {
            Double value = gauge.value();
            if (value != null && !value.isNaN() && !value.isInfinite()) {
                sum += value;
            }
        }
        return sum;
    }

    private Search search(String name, String... tags) {
        Search search = registry.find(name);
        return tags.length == 0 ? search : search.tags(tags);
    }

    private static AlertCandidate critical(String rule, String message, Number value, Number threshold) {
        return new AlertCandidate(rule, AlertCandidate.SEVERITY_CRITICAL, message, value, threshold);
    }

    private static AlertCandidate warning(String rule, String message, Number value, Number threshold) {
        return new AlertCandidate(rule, AlertCandidate.SEVERITY_WARNING, message, value, threshold);
    }

    private static double round2(double value) {
        return Math.round(value * 100d) / 100d;
    }

    private static String fmt2(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static long toMb(double bytes) {
        return Math.round(bytes / 1024d / 1024d);
    }

    private static double toGb(double bytes) {
        return Math.round(bytes / 1024d / 1024d / 1024d * 10d) / 10d;
    }

    private static String join(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(values.get(i));
        }
        return builder.toString();
    }
}
