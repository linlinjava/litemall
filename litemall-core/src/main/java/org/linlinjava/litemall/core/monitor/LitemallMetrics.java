package org.linlinjava.litemall.core.monitor;

/**
 * 业务指标静态门面：让埋点调用点只保留一行，不再各自注入 {@link BusinessMetrics} 并判空。
 *
 * <p>生命周期约定：
 * <ul>
 * <li>生产环境由 Spring 容器在 {@link BusinessMetrics} 初始化完成（{@code @PostConstruct}）
 * 时调用 {@link #bind(BusinessMetrics)}，销毁时调用 {@link #unbind(BusinessMetrics)}；</li>
 * <li>单元测试可手动 {@link #bind(BusinessMetrics)}、{@link #unbind(BusinessMetrics)} 或
 * {@link #clear()} 切换/重置委托；</li>
 * <li>没有容器、没有指标 bean 或已解绑时，所有方法都是安全 no-op，不影响业务链路。</li>
 * </ul>
 *
 * <p>命名说明：类名使用 {@code LitemallMetrics} 而非 {@code Metrics}，避免与 Micrometer 自带的
 * {@code io.micrometer.core.instrument.Metrics} 产生歧义。
 */
public final class LitemallMetrics {

    private static final Object LOCK = new Object();

    /** 当前生效的指标实现；null 表示尚未装配或已解绑，全部方法降级为 no-op */
    private static volatile BusinessMetrics delegate;

    private LitemallMetrics() {
    }

    /** 绑定指标实现（容器启动 / 测试注册） */
    public static void bind(BusinessMetrics metrics) {
        synchronized (LOCK) {
            delegate = metrics;
        }
    }

    /** 解绑：仅当当前委托就是该实例时才清空，避免误清其他实例的绑定 */
    public static void unbind(BusinessMetrics metrics) {
        synchronized (LOCK) {
            if (delegate == metrics) {
                delegate = null;
            }
        }
    }

    /** 强制清空委托，供测试重置用；生产代码不要调用 */
    public static void clear() {
        synchronized (LOCK) {
            delegate = null;
        }
    }

    /** 转发下单埋点；即使 delegate 改变，也始终返回传入的 result 引用本身 */
    public static Object orderSubmit(Object result) {
        BusinessMetrics metrics = delegate;
        if (metrics != null) {
            metrics.recordOrderSubmit(result);
        }
        return result;
    }

    /** 转发支付回调埋点；始终返回传入的 result 引用本身 */
    public static Object payNotify(Object result) {
        BusinessMetrics metrics = delegate;
        if (metrics != null) {
            metrics.recordPayNotify(result);
        }
        return result;
    }

    /** 转发退款埋点；始终返回传入的 result 引用本身 */
    public static Object refund(Object result) {
        BusinessMetrics metrics = delegate;
        if (metrics != null) {
            metrics.recordRefund(result);
        }
        return result;
    }

    /** 转发订单超时取消埋点（outcome: success / skipped / error） */
    public static void orderTimeoutCancel(String outcome) {
        BusinessMetrics metrics = delegate;
        if (metrics != null) {
            metrics.recordOrderTimeoutCancel(outcome);
        }
    }

    /** 转发限流拒绝埋点（rule: global / sensitive） */
    public static void rateLimited(String rule) {
        BusinessMetrics metrics = delegate;
        if (metrics != null) {
            metrics.recordRateLimited(rule);
        }
    }

    /** 转发定时任务埋点（task: order_unconfirm / order_comment / coupon_expired / db_backup） */
    public static void scheduledJob(String task, boolean success) {
        BusinessMetrics metrics = delegate;
        if (metrics != null) {
            metrics.recordScheduledJob(task, success);
        }
    }
}
