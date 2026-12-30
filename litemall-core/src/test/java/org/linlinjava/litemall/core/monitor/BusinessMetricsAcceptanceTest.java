package org.linlinjava.litemall.core.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 业务指标独立验收（QA 视角，独立于实现方 BusinessMetricsTest）。
 * <p>
 * 关注点：
 * 1) classify 的完整边界矩阵（含实现方未覆盖的 0L / 0.0 / 非整数串 / 负值 / 429 等）；
 * 2) 六个指标的名称、tag 键、tag 取值必须严格等于规格，且为有界取值集合；
 * 3) record* 返回原引用、不修改 result 内容；
 * 4) 预注册零值序列：启动即有全部 20 条时间序列；
 * 5) registry 为 null 时任何方法都是无副作用 no-op。
 */
public class BusinessMetricsAcceptanceTest {

    private MeterRegistry registry;
    private BusinessMetrics metrics;

    @BeforeEach
    public void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new BusinessMetrics(registry);
    }

    // ---------- helpers ----------

    private static Map<String, Object> body(Object errno) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("errno", errno);
        map.put("errmsg", "msg");
        return map;
    }

    private static Map<String, Object> bodyWithoutErrno() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("errmsg", "msg");
        map.put("data", null);
        return map;
    }

    private Counter counter(String name, String... tags) {
        return registry.find(name).tags(tags).counter();
    }

    private double count(String name, String... tags) {
        Counter c = counter(name, tags);
        return c == null ? -1d : c.count();
    }

    private Set<String> tagValues(String name, String tagKey) {
        Set<String> values = new HashSet<String>();
        for (Counter c : registry.find(name).counters()) {
            String v = c.getId().getTag(tagKey);
            values.add(v == null ? "<null>" : v);
        }
        return values;
    }

    private static Set<String> set(String... values) {
        return new HashSet<String>(Arrays.asList(values));
    }

    // ---------- 1. classify 边界矩阵 ----------

    @Test
    public void classifyBoundaryMatrix() {
        // success：errno 为 0 或 "0"（允许首尾空白）
        assertEquals("success", BusinessMetrics.classify(body(0)));
        assertEquals("success", BusinessMetrics.classify(body("0")));
        assertEquals("success", BusinessMetrics.classify(body(" 0 ")));
        assertEquals("success", BusinessMetrics.classify(body(0L)));
        assertEquals("success", BusinessMetrics.classify(body(0.0d)));

        // error：-1 / 502 / 505，Number 与数字字符串同支
        assertEquals("error", BusinessMetrics.classify(body(-1)));
        assertEquals("error", BusinessMetrics.classify(body("-1")));
        assertEquals("error", BusinessMetrics.classify(body(502)));
        assertEquals("error", BusinessMetrics.classify(body("502")));
        assertEquals("error", BusinessMetrics.classify(body(" 502 ")));
        assertEquals("error", BusinessMetrics.classify(body(502L)));
        assertEquals("error", BusinessMetrics.classify(body("502\t")));
        assertEquals("error", BusinessMetrics.classify(body(505)));
        assertEquals("error", BusinessMetrics.classify(body("505")));

        // rejected：其余全部
        assertEquals("rejected", BusinessMetrics.classify(body(501)));
        assertEquals("rejected", BusinessMetrics.classify(body("501")));
        assertEquals("rejected", BusinessMetrics.classify(body(702)));
        assertEquals("rejected", BusinessMetrics.classify(body(429)));
        assertEquals("rejected", BusinessMetrics.classify(body(-2)));
        assertEquals("rejected", BusinessMetrics.classify(body("502.5")));
        assertEquals("rejected", BusinessMetrics.classify(body(502.5d)));
        assertEquals("rejected", BusinessMetrics.classify(body("abc")));
        assertEquals("rejected", BusinessMetrics.classify(body("")));
        assertEquals("rejected", BusinessMetrics.classify(body("   ")));
        assertEquals("rejected", BusinessMetrics.classify(body(Boolean.TRUE)));
        assertEquals("rejected", BusinessMetrics.classify(body(null)));
        assertEquals("rejected", BusinessMetrics.classify(bodyWithoutErrno()));
        assertEquals("rejected", BusinessMetrics.classify(null));
        assertEquals("rejected", BusinessMetrics.classify(""));
        assertEquals("rejected", BusinessMetrics.classify(Collections.singletonList(0)));
        assertEquals("rejected", BusinessMetrics.classify(200));
        assertEquals("rejected", BusinessMetrics.classify(Double.NaN));
    }

    @Test
    public void classifyOnUnmodifiableAndSpecialNumberShapes() {
        // 只读 Map 不会被尝试写入，且不因异常值抛错
        Map<String, Object> immutable = Collections.unmodifiableMap(body(0));
        assertEquals("success", BusinessMetrics.classify(immutable));

        // 非有限数与超大数按 rejected 兜底，绝对值溢出也不得抛异常
        assertEquals("rejected", BusinessMetrics.classify(body(Double.POSITIVE_INFINITY)));
        assertEquals("rejected", BusinessMetrics.classify(body(Double.NEGATIVE_INFINITY)));
        assertEquals("rejected", BusinessMetrics.classify(body(Long.MAX_VALUE)));
    }

    // ---------- 2. 六个指标：名称、tag、有界取值 ----------

    @Test
    public void orderSubmitMetricNameAndTagValues() {
        Map<String, Object> ok = body(0);
        Map<String, Object> rejected = body(501);
        Map<String, Object> error = body(502);

        assertSame(ok, metrics.recordOrderSubmit(ok));
        assertSame(rejected, metrics.recordOrderSubmit(rejected));
        assertSame(error, metrics.recordOrderSubmit(error));
        assertSame(error, metrics.recordOrderSubmit(error));

        assertEquals(1d, count("litemall_order_submit_total", "result", "success"));
        assertEquals(1d, count("litemall_order_submit_total", "result", "rejected"));
        assertEquals(2d, count("litemall_order_submit_total", "result", "error"));
        assertEquals(set("success", "rejected", "error"),
                tagValues("litemall_order_submit_total", "result"),
                "result 标签必须严格为规格三值，不得出现无界维度");

        // 每条时间序列只有 result 一个 tag，不得掺入 userId/orderId 等
        for (Counter c : registry.find("litemall_order_submit_total").counters()) {
            assertEquals(1, c.getId().getTags().size());
            assertEquals("result", c.getId().getTags().get(0).getKey());
        }
    }

    @Test
    public void payNotifyMetricCollapsesToSuccessAndFail() {
        Map<String, Object> ok = body(0);
        Map<String, Object> rejected = body(501);
        Map<String, Object> error = body(502);

        assertSame(ok, metrics.recordPayNotify(ok));
        metrics.recordPayNotify(rejected);
        metrics.recordPayNotify(error);
        metrics.recordPayNotify(null);

        assertEquals(1d, count("litemall_pay_notify_total", "result", "success"));
        assertEquals(3d, count("litemall_pay_notify_total", "result", "fail"));
        assertEquals(set("success", "fail"), tagValues("litemall_pay_notify_total", "result"));
        for (Counter c : registry.find("litemall_pay_notify_total").counters()) {
            assertEquals(1, c.getId().getTags().size());
            assertEquals("result", c.getId().getTags().get(0).getKey());
        }
    }

    @Test
    public void refundMetricCollapsesToSuccessAndFail() {
        Map<String, Object> ok = body(0);
        Map<String, Object> rejected = body(702);
        Map<String, Object> error = body(505);

        assertSame(ok, metrics.recordRefund(ok));
        metrics.recordRefund(rejected);
        metrics.recordRefund(error);
        metrics.recordRefund("not-a-map");

        assertEquals(1d, count("litemall_refund_total", "result", "success"));
        assertEquals(3d, count("litemall_refund_total", "result", "fail"));
        assertEquals(set("success", "fail"), tagValues("litemall_refund_total", "result"));
        for (Counter c : registry.find("litemall_refund_total").counters()) {
            assertEquals(1, c.getId().getTags().size());
            assertEquals("result", c.getId().getTags().get(0).getKey());
        }
    }

    @Test
    public void orderTimeoutCancelMetricHasThreeBoundedOutcomes() {
        metrics.recordOrderTimeoutCancel("success");
        metrics.recordOrderTimeoutCancel("skipped");
        metrics.recordOrderTimeoutCancel("error");
        metrics.recordOrderTimeoutCancel("whatever");
        metrics.recordOrderTimeoutCancel(null);

        assertEquals(1d, count("litemall_order_timeout_cancel_total", "result", "success"));
        assertEquals(1d, count("litemall_order_timeout_cancel_total", "result", "skipped"));
        assertEquals(3d, count("litemall_order_timeout_cancel_total", "result", "error"));
        assertEquals(set("success", "skipped", "error"),
                tagValues("litemall_order_timeout_cancel_total", "result"),
                "非法 outcome 必须收敛回已有取值，不得生成新 tag");
    }

    @Test
    public void rateLimitMetricUsesRuleTagOnly() {
        metrics.recordRateLimited("global");
        metrics.recordRateLimited("global");
        metrics.recordRateLimited("sensitive");
        metrics.recordRateLimited("anything-else");

        assertEquals(3d, count("litemall_rate_limit_rejected_total", "rule", "global"));
        assertEquals(1d, count("litemall_rate_limit_rejected_total", "rule", "sensitive"));
        assertEquals(set("global", "sensitive"),
                tagValues("litemall_rate_limit_rejected_total", "rule"),
                "rule 标签值只能是 global / sensitive");
        for (Counter c : registry.find("litemall_rate_limit_rejected_total").counters()) {
            assertEquals(1, c.getId().getTags().size());
            assertEquals("rule", c.getId().getTags().get(0).getKey());
        }
    }

    @Test
    public void scheduledJobMetricWhitelistsTaskAndResultTags() {
        metrics.recordScheduledJob("order_unconfirm", true);
        metrics.recordScheduledJob("order_comment", false);
        metrics.recordScheduledJob("coupon_expired", true);
        metrics.recordScheduledJob("db_backup", false);
        metrics.recordScheduledJob("db_backup", false);
        metrics.recordScheduledJob("unknown_task", true);
        metrics.recordScheduledJob(null, true);

        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_unconfirm", "result", "success"));
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_comment", "result", "fail"));
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "coupon_expired", "result", "success"));
        assertEquals(2d, count("litemall_scheduled_job_total", "task", "db_backup", "result", "fail"));
        assertEquals(set("order_unconfirm", "order_comment", "coupon_expired", "db_backup"),
                tagValues("litemall_scheduled_job_total", "task"),
                "未知任务名不得进入指标（否则 tag 基数无界）");
        assertEquals(set("success", "fail"), tagValues("litemall_scheduled_job_total", "result"));
        for (Counter c : registry.find("litemall_scheduled_job_total").counters()) {
            List<Tag> tags = c.getId().getTags();
            assertEquals(2, tags.size());
            Set<String> keys = new HashSet<String>();
            for (Tag t : tags) {
                keys.add(t.getKey());
            }
            assertEquals(set("task", "result"), keys);
        }
    }

    // ---------- 3. 返回原引用 + 不修改入参 ----------

    @Test
    public void recordMethodsReturnSameReferenceAndDoNotMutateResult() {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("errno", 0);
        result.put("errmsg", "成功");
        result.put("data", Collections.singletonMap("orderId", 42));
        Map<String, Object> snapshot = new LinkedHashMap<String, Object>(result);

        Object returnedSubmit = metrics.recordOrderSubmit(result);
        Object returnedPay = metrics.recordPayNotify(result);
        Object returnedRefund = metrics.recordRefund(result);

        assertSame(result, returnedSubmit);
        assertSame(result, returnedPay);
        assertSame(result, returnedRefund);
        assertEquals(snapshot, result, "record* 不得修改传入 result 的内容");

        // 非 Map 结果同样原引用返回
        Object plain = "plain-result";
        assertSame(plain, metrics.recordOrderSubmit(plain));
        assertSame(plain, metrics.recordPayNotify(plain));
        assertSame(plain, metrics.recordRefund(plain));
        assertSame(null, metrics.recordOrderSubmit(null));
    }

    // ---------- 4. 启动预注册：20 条零值序列 ----------

    @Test
    public void allTwentySeriesPreRegisteredAtZeroBeforeAnyEvent() {
        assertEquals(set("success", "rejected", "error"),
                tagValues("litemall_order_submit_total", "result"));
        assertEquals(set("success", "fail"), tagValues("litemall_pay_notify_total", "result"));
        assertEquals(set("success", "fail"), tagValues("litemall_refund_total", "result"));
        assertEquals(set("success", "skipped", "error"),
                tagValues("litemall_order_timeout_cancel_total", "result"));
        assertEquals(set("global", "sensitive"), tagValues("litemall_rate_limit_rejected_total", "rule"));
        assertEquals(set("order_unconfirm", "order_comment", "coupon_expired", "db_backup"),
                tagValues("litemall_scheduled_job_total", "task"));

        // 关键组合都必须已存在且为 0：未发生事件时抓取端点也能看到完整序列
        String[][] expected = {
                {"litemall_order_submit_total", "result", "success"},
                {"litemall_order_submit_total", "result", "rejected"},
                {"litemall_order_submit_total", "result", "error"},
                {"litemall_pay_notify_total", "result", "success"},
                {"litemall_pay_notify_total", "result", "fail"},
                {"litemall_refund_total", "result", "success"},
                {"litemall_refund_total", "result", "fail"},
                {"litemall_order_timeout_cancel_total", "result", "success"},
                {"litemall_order_timeout_cancel_total", "result", "skipped"},
                {"litemall_order_timeout_cancel_total", "result", "error"},
                {"litemall_rate_limit_rejected_total", "rule", "global"},
                {"litemall_rate_limit_rejected_total", "rule", "sensitive"},
        };
        for (String[] e : expected) {
            Counter c = counter(e[0], e[1], e[2]);
            assertNotNull(c, "预注册缺失: " + e[0] + "{" + e[1] + "=" + e[2] + "}");
            assertEquals(0d, c.count(), "新构造的组件计数必须从 0 开始: " + e[0]);
        }
        for (String task : new String[]{"order_unconfirm", "order_comment", "coupon_expired", "db_backup"}) {
            for (String result : new String[]{"success", "fail"}) {
                Counter c = counter("litemall_scheduled_job_total", "task", task, "result", result);
                assertNotNull(c, "预注册缺失: scheduled " + task + "/" + result);
                assertEquals(0d, c.count());
            }
        }
        assertEquals(20, registry.getMeters().size(), "初始注册的 Counter 总数应为 20（3+2+2+3+2+8）");
    }

    // ---------- 5. registry 为 null：全部 no-op ----------

    @Test
    public void nullRegistryIsCompleteNoOpAndNeverThrows() {
        BusinessMetrics noop = new BusinessMetrics((MeterRegistry) null);
        Map<String, Object> body = body(0);

        assertSame(body, noop.recordOrderSubmit(body));
        assertSame(body, noop.recordPayNotify(body));
        assertSame(body, noop.recordRefund(body));
        assertSame(null, noop.recordOrderSubmit(null));

        noop.recordOrderTimeoutCancel("success");
        noop.recordOrderTimeoutCancel("skipped");
        noop.recordOrderTimeoutCancel("error");
        noop.recordRateLimited("global");
        noop.recordRateLimited("sensitive");
        noop.recordScheduledJob("order_unconfirm", true);
        noop.recordScheduledJob("db_backup", false);
        noop.recordScheduledJob("bogus", true);
        // 无注册表时静态归类仍可用
        assertEquals("success", BusinessMetrics.classify(body));
        assertEquals("rejected", BusinessMetrics.classify(null));
    }
}
