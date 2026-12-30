package org.linlinjava.litemall.core.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 业务指标计数器：把关键业务动作的成败以 Micrometer Counter 暴露到 /actuator/prometheus。
 *
 * <p>设计约定：
 * <ul>
 * <li>只使用有界 tag（result / rule / task），不带 userId、orderId、IP 等无界维度；</li>
 * <li>所有 record 方法只增加计数，返回入参对象本身，不修改其内容或引用；</li>
 * <li>MeterRegistry 缺失（如 core 模块的轻量单测）时全部安全 no-op，不影响业务链路。</li>
 * </ul>
 *
 * <p>容器生命周期：本类作为 Spring bean 初始化完成后由 {@code @PostConstruct} 自动注册到静态门面
 * {@link LitemallMetrics}（调用点只需一行 {@code LitemallMetrics.xxx(...)}，无需各自注入判空）；
 * 容器销毁时通过 {@code @PreDestroy} 解绑。直接 {@code new BusinessMetrics(registry)}（单测）
 * 不会触发注册，避免用例间互相污染。
 *
 * <p>指标清单：
 * <pre>
 * litemall_order_submit_total{result=success|rejected|error}
 * litemall_pay_notify_total{result=success|fail}
 * litemall_refund_total{result=success|fail}
 * litemall_order_timeout_cancel_total{result=success|skipped|error}
 * litemall_rate_limit_rejected_total{rule=global|sensitive}
 * litemall_scheduled_job_total{task=order_unconfirm|order_comment|coupon_expired|db_backup,result=success|fail}
 * </pre>
 */
@Component
public class BusinessMetrics {

    static final String ORDER_SUBMIT_TOTAL = "litemall_order_submit_total";
    static final String PAY_NOTIFY_TOTAL = "litemall_pay_notify_total";
    static final String REFUND_TOTAL = "litemall_refund_total";
    static final String ORDER_TIMEOUT_CANCEL_TOTAL = "litemall_order_timeout_cancel_total";
    static final String RATE_LIMIT_REJECTED_TOTAL = "litemall_rate_limit_rejected_total";
    static final String SCHEDULED_JOB_TOTAL = "litemall_scheduled_job_total";

    private static final String TAG_RESULT = "result";
    private static final String TAG_RULE = "rule";
    private static final String TAG_TASK = "task";

    private static final String[] SCHEDULED_TASK_NAMES = {
            "order_unconfirm", "order_comment", "coupon_expired", "db_backup"
    };
    private static final Set<String> SCHEDULED_TASKS =
            new HashSet<String>(Arrays.asList(SCHEDULED_TASK_NAMES));

    private final MeterRegistry registry;

    /**
     * Spring 构造：容器里可能没有 MeterRegistry（core 模块的部分测试上下文），
     * 通过 ObjectProvider 取不到时降级为 no-op。
     */
    @Autowired
    public BusinessMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this(registryProvider == null ? null : registryProvider.getIfAvailable());
    }

    /** 供单测显式注入注册表 */
    public BusinessMetrics(MeterRegistry registry) {
        this.registry = registry;
        preRegister();
    }

    /** 容器初始化完成（依赖注入与预注册均已就绪）后，注册为静态门面的委托 */
    @PostConstruct
    public void registerToFacade() {
        LitemallMetrics.bind(this);
    }

    /** 容器销毁时解绑（仅当门面当前委托就是本实例时才清空） */
    @PreDestroy
    public void unregisterFromFacade() {
        LitemallMetrics.unbind(this);
    }

    /**
     * 按 litemall 统一响应体的 errno 归类：
     * <ul>
     * <li>0（数字或字符串 "0"）→ success；</li>
     * <li>-1 / 502 / 505（数字或数字字符串）→ error（系统级失败：未捕获异常为 502）；</li>
     * <li>其余（其他业务码、errno 缺失、非 Map、null、解析不出数字）→ rejected。</li>
     * </ul>
     */
    public static String classify(Object result) {
        if (!(result instanceof Map)) {
            return "rejected";
        }
        Integer errno = parseErrno(((Map<?, ?>) result).get("errno"));
        if (errno == null) {
            return "rejected";
        }
        if (errno == 0) {
            return "success";
        }
        if (errno == -1 || errno == 502 || errno == 505) {
            return "error";
        }
        return "rejected";
    }

    public Object recordOrderSubmit(Object result) {
        increment(ORDER_SUBMIT_TOTAL, TAG_RESULT, classify(result));
        return result;
    }

    public Object recordPayNotify(Object result) {
        increment(PAY_NOTIFY_TOTAL, TAG_RESULT, "success".equals(classify(result)) ? "success" : "fail");
        return result;
    }

    public Object recordRefund(Object result) {
        increment(REFUND_TOTAL, TAG_RESULT, "success".equals(classify(result)) ? "success" : "fail");
        return result;
    }

    public void recordOrderTimeoutCancel(String outcome) {
        String normalized = "success".equals(outcome) || "skipped".equals(outcome) ? outcome : "error";
        increment(ORDER_TIMEOUT_CANCEL_TOTAL, TAG_RESULT, normalized);
    }

    public void recordRateLimited(String rule) {
        increment(RATE_LIMIT_REJECTED_TOTAL, TAG_RULE, "sensitive".equals(rule) ? "sensitive" : "global");
    }

    public void recordScheduledJob(String task, boolean success) {
        if (task == null || !SCHEDULED_TASKS.contains(task)) {
            return;
        }
        increment(SCHEDULED_JOB_TOTAL, TAG_TASK, task, TAG_RESULT, success ? "success" : "fail");
    }

    private static Integer parseErrno(Object value) {
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            if (Double.isNaN(number) || Double.isInfinite(number)) {
                return null;
            }
            if (number != Math.rint(number) || number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                return null;
            }
            return (int) number;
        }
        if (value instanceof CharSequence) {
            String text = value.toString().trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return Integer.valueOf(text);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** 启动时预注册全部指标序列，保证未发生事件时抓取端点也能看到 0 值 */
    private void preRegister() {
        if (registry == null) {
            return;
        }
        for (String result : new String[]{"success", "rejected", "error"}) {
            counter(ORDER_SUBMIT_TOTAL, TAG_RESULT, result);
        }
        for (String result : new String[]{"success", "fail"}) {
            counter(PAY_NOTIFY_TOTAL, TAG_RESULT, result);
            counter(REFUND_TOTAL, TAG_RESULT, result);
        }
        for (String result : new String[]{"success", "skipped", "error"}) {
            counter(ORDER_TIMEOUT_CANCEL_TOTAL, TAG_RESULT, result);
        }
        for (String rule : new String[]{"global", "sensitive"}) {
            counter(RATE_LIMIT_REJECTED_TOTAL, TAG_RULE, rule);
        }
        for (String task : SCHEDULED_TASK_NAMES) {
            for (String result : new String[]{"success", "fail"}) {
                counter(SCHEDULED_JOB_TOTAL, TAG_TASK, task, TAG_RESULT, result);
            }
        }
    }

    private Counter counter(String name, String... tags) {
        return registry == null ? null : registry.counter(name, tags);
    }

    private void increment(String name, String... tags) {
        Counter counter = counter(name, tags);
        if (counter != null) {
            counter.increment();
        }
    }
}
