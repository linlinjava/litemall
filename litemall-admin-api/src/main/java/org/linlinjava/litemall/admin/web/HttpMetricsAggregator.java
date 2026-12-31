package org.linlinjava.litemall.admin.web;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.CountAtBucket;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * HTTP 请求指标聚合：把 {@code http.server.requests} 下按 uri/method/status 分维的多个 Timer
 * 合并为总量、错误数、按 uri+method 的均值与 P95/P99。
 *
 * <p>分位数口径：取各 Timer 快照的直方图桶（{@code histogramCounts()}，cumulative count，
 * 桶单位秒），按「桶上界（毫秒）」跨 status 求和合并，再用最近秩法（目标 rank = p * 总请求数，
 * 取累计计数首次达到 rank 的桶上界）近似；没有桶数据（未配置 SLO/直方图）或总数为 0 时返回 0。
 */
final class HttpMetricsAggregator {

    private static final int MAX_BY_URI = 20;
    private static final double P95 = 0.95d;
    private static final double P99 = 0.99d;

    private HttpMetricsAggregator() {
    }

    static Map<String, Object> aggregate(Collection<Timer> timers) {
        long total = 0L;
        long errors4xx = 0L;
        long errors5xx = 0L;
        TreeMap<Double, Long> allBuckets = new TreeMap<Double, Long>();
        Map<String, HttpGroup> groups = new LinkedHashMap<String, HttpGroup>();

        for (Timer timer : timers) {
            HistogramSnapshot snapshot = timer.takeSnapshot();
            long count = snapshot.count();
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
            group.totalTimeMs += snapshot.total(TimeUnit.MILLISECONDS);
            mergeBuckets(snapshot.histogramCounts(), group.buckets);
            mergeBuckets(snapshot.histogramCounts(), allBuckets);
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
            item.put("avgMillis", round1(group.totalTimeMs / group.count));
            item.put("p95Millis", percentileMillis(group.buckets, group.count, P95));
            item.put("p99Millis", percentileMillis(group.buckets, group.count, P99));
            byUri.add(item);
        }

        Map<String, Object> http = new LinkedHashMap<String, Object>();
        http.put("total", total);
        http.put("errors5xx", errors5xx);
        http.put("errors4xx", errors4xx);
        http.put("p95Millis", percentileMillis(allBuckets, total, P95));
        http.put("p99Millis", percentileMillis(allBuckets, total, P99));
        http.put("byUri", byUri);
        return http;
    }

    /** 合并各 Timer 的直方图桶：key 为桶上界（毫秒），value 为该桶累计计数（跨 status 求和） */
    private static void mergeBuckets(CountAtBucket[] buckets, TreeMap<Double, Long> target) {
        if (buckets == null) {
            return;
        }
        for (CountAtBucket bucket : buckets) {
            long count = Math.round(bucket.count());
            if (count <= 0L) {
                continue;
            }
            double boundMs = bucket.bucket(TimeUnit.MILLISECONDS);
            if (Double.isNaN(boundMs) || Double.isInfinite(boundMs)) {
                continue;
            }
            Long existing = target.get(boundMs);
            target.put(boundMs, existing == null ? count : existing + count);
        }
    }

    /**
     * 最近秩法求分位桶上界（毫秒，保留 1 位小数）：目标 rank = percentile * total，
     * 取累计计数首次达到 rank 的最小桶；所有桶累计都不足时用最大桶上界近似。
     */
    static double percentileMillis(TreeMap<Double, Long> cumulativeBuckets, long total, double percentile) {
        if (cumulativeBuckets.isEmpty() || total <= 0L) {
            return 0d;
        }
        double rank = percentile * total;
        double lastBound = 0d;
        for (Map.Entry<Double, Long> entry : cumulativeBuckets.entrySet()) {
            lastBound = entry.getKey();
            if (entry.getValue() >= rank) {
                return round1(lastBound);
            }
        }
        return round1(lastBound);
    }

    private static double round1(double value) {
        return Math.round(value * 10d) / 10d;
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
        private final TreeMap<Double, Long> buckets = new TreeMap<Double, Long>();

        private HttpGroup(String uri, String method) {
            this.uri = uri;
            this.method = method;
        }
    }
}
