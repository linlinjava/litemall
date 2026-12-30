package org.linlinjava.litemall.core.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * QA 独立验收：静态门面 {@link LitemallMetrics} 的生命周期、隔离与容器接入。
 * <p>
 * 与实现方单测的区别在于边界选择：
 * <ul>
 *   <li>两个委托交替 bind/unbind 时的隔离（不误清新绑定、不复活旧绑定）；</li>
 *   <li>unbind(null) 不得清掉任何现有绑定；</li>
 *   <li>result 为 null / 非 Map 时仍返回原引用，且确实发生过转发；</li>
 *   <li>白名单外的 task 不产生新时间序列（序列总数不增长）；</li>
 *   <li>Spring 容器真实调用 {@code @PostConstruct}/{@code @PreDestroy} 完成绑定与解绑；</li>
 *   <li>结构约束：类 final、无公开构造、delegate 为 volatile、直接 new 不触发绑定。</li>
 * </ul>
 */
public class MetricsFacadeLifecycleAcceptanceTest {

    private SimpleMeterRegistry registryA;
    private BusinessMetrics metricsA;
    private SimpleMeterRegistry registryB;
    private BusinessMetrics metricsB;

    @BeforeEach
    public void setUp() {
        LitemallMetrics.clear();
        registryA = new SimpleMeterRegistry();
        metricsA = new BusinessMetrics(registryA);
        registryB = new SimpleMeterRegistry();
        metricsB = new BusinessMetrics(registryB);
    }

    @AfterEach
    public void tearDown() {
        LitemallMetrics.clear();
    }

    private static Map<String, Object> body(int errno) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("errno", errno);
        map.put("errmsg", "msg");
        return map;
    }

    private static double count(SimpleMeterRegistry registry, String name, String... tags) {
        Counter counter = registry.find(name).tags(tags).counter();
        return counter == null ? -1d : counter.count();
    }

    @Test
    public void unbindOldDelegateAfterNewBindMustNotClearNewBinding() {
        LitemallMetrics.bind(metricsA);
        LitemallMetrics.bind(metricsB);

        // 旧实例的销毁回调晚于新实例的绑定：绝不能把 B 清掉
        LitemallMetrics.unbind(metricsA);

        LitemallMetrics.orderSubmit(body(0));
        assertEquals(1d, count(registryB, "litemall_order_submit_total", "result", "success"),
                "B 仍应是当前委托");
        assertEquals(0d, count(registryA, "litemall_order_submit_total", "result", "success"),
                "已解绑的 A 不应收到计数");
    }

    @Test
    public void unbindCurrentDelegateDoesNotResurrectPreviousDelegate() {
        LitemallMetrics.bind(metricsA);
        LitemallMetrics.bind(metricsB);
        LitemallMetrics.unbind(metricsB);

        Map<String, Object> result = body(0);
        assertSame(result, LitemallMetrics.orderSubmit(result));
        assertEquals(0d, count(registryA, "litemall_order_submit_total", "result", "success"),
                "解绑后应回到 no-op，不得回退到 A");
        assertEquals(0d, count(registryB, "litemall_order_submit_total", "result", "success"));
    }

    @Test
    public void unbindNullNeverClearsExistingBinding() {
        LitemallMetrics.bind(metricsA);

        LitemallMetrics.unbind(null);

        LitemallMetrics.orderSubmit(body(0));
        assertEquals(1d, count(registryA, "litemall_order_submit_total", "result", "success"),
                "unbind(null) 不得清掉当前委托");
    }

    @Test
    public void bindNullTurnsFacadeIntoCompleteNoOpWithoutThrowing() {
        LitemallMetrics.bind(metricsA);
        LitemallMetrics.orderSubmit(body(0));
        assertEquals(1d, count(registryA, "litemall_order_submit_total", "result", "success"));

        LitemallMetrics.bind(null);

        Map<String, Object> result = body(0);
        assertSame(result, LitemallMetrics.orderSubmit(result));
        assertSame(result, LitemallMetrics.payNotify(result));
        assertSame(result, LitemallMetrics.refund(result));
        LitemallMetrics.orderTimeoutCancel("success");
        LitemallMetrics.rateLimited("global");
        LitemallMetrics.scheduledJob("db_backup", true);

        assertEquals(1d, count(registryA, "litemall_order_submit_total", "result", "success"),
                "bind(null) 后不得继续转发到旧委托");
        assertEquals(0d, count(registryA, "litemall_scheduled_job_total", "task", "db_backup", "result", "success"));
    }

    @Test
    public void clearMakesAllSixMethodsNoOpAndStillReturnsOriginalReference() {
        LitemallMetrics.bind(metricsA);
        LitemallMetrics.clear();

        Map<String, Object> result = body(0);
        assertSame(result, LitemallMetrics.orderSubmit(result));
        assertSame(result, LitemallMetrics.payNotify(result));
        assertSame(result, LitemallMetrics.refund(result));
        LitemallMetrics.orderTimeoutCancel("error");
        LitemallMetrics.rateLimited("sensitive");
        LitemallMetrics.scheduledJob("coupon_expired", false);

        assertEquals(0d, count(registryA, "litemall_order_submit_total", "result", "success"));
        assertEquals(0d, count(registryA, "litemall_pay_notify_total", "result", "success"));
        assertEquals(0d, count(registryA, "litemall_refund_total", "result", "success"));
        assertEquals(0d, count(registryA, "litemall_order_timeout_cancel_total", "result", "error"));
        assertEquals(0d, count(registryA, "litemall_rate_limit_rejected_total", "rule", "sensitive"));
        assertEquals(0d, count(registryA, "litemall_scheduled_job_total", "task", "coupon_expired", "result", "fail"));
    }

    @Test
    public void resultMethodsForwardButAlwaysReturnOriginalReferenceIncludingNullAndNonMap() {
        final Object sentinel = new Object();
        final int[] invocations = new int[3];
        BusinessMetrics tampering = new BusinessMetrics(new SimpleMeterRegistry()) {
            @Override
            public Object recordOrderSubmit(Object result) {
                invocations[0]++;
                return sentinel;
            }

            @Override
            public Object recordPayNotify(Object result) {
                invocations[1]++;
                return sentinel;
            }

            @Override
            public Object recordRefund(Object result) {
                invocations[2]++;
                return sentinel;
            }
        };
        LitemallMetrics.bind(tampering);

        Map<String, Object> map = body(0);
        String text = "not-a-map";
        Object[] inputs = {map, text, null};

        for (Object input : inputs) {
            assertSame(input, LitemallMetrics.orderSubmit(input), "orderSubmit 必须原样透传入参引用");
            assertSame(input, LitemallMetrics.payNotify(input), "payNotify 必须原样透传入参引用");
            assertSame(input, LitemallMetrics.refund(input), "refund 必须原样透传入参引用");
        }
        assertEquals(inputs.length, invocations[0], "orderSubmit 每次调用都应转发到委托");
        assertEquals(inputs.length, invocations[1], "payNotify 每次调用都应转发到委托");
        assertEquals(inputs.length, invocations[2], "refund 每次调用都应转发到委托");
    }

    @Test
    public void scheduledJobWhitelistRejectsUnknownAndNullTask() {
        LitemallMetrics.bind(metricsA);
        int seriesBefore = registryA.find("litemall_scheduled_job_total").counters().size();
        assertEquals(8, seriesBefore, "四个白名单任务 × 两个结果 = 8 条时间序列");

        LitemallMetrics.scheduledJob("qa_unknown_task", true);
        LitemallMetrics.scheduledJob(null, true);
        LitemallMetrics.scheduledJob("", false);

        int seriesAfter = registryA.find("litemall_scheduled_job_total").counters().size();
        assertEquals(seriesBefore, seriesAfter, "白名单外 task 不得产生新的时间序列（防止基数爆炸）");

        LitemallMetrics.scheduledJob("db_backup", false);
        assertEquals(1d, count(registryA, "litemall_scheduled_job_total", "task", "db_backup", "result", "fail"),
                "白名单内 task 仍应正常计数");
    }

    @Test
    public void facadeStructureConstraintsHold() throws Exception {
        assertTrue(Modifier.isFinal(LitemallMetrics.class.getModifiers()), "LitemallMetrics 必须是 final");
        Constructor<?>[] constructors = LitemallMetrics.class.getDeclaredConstructors();
        assertEquals(1, constructors.length, "只应有一个构造器");
        assertTrue(Modifier.isPrivate(constructors[0].getModifiers()), "构造器必须私有，防止被实例化");

        Field delegate = LitemallMetrics.class.getDeclaredField("delegate");
        assertTrue(Modifier.isStatic(delegate.getModifiers()), "delegate 必须是静态字段");
        assertTrue(Modifier.isVolatile(delegate.getModifiers()),
                "delegate 必须是 volatile，保证容器线程的绑定对业务线程可见");
    }

    @Test
    public void directConstructionNeverBindsFacade() {
        assertNull(ReflectionTestUtils.getField(LitemallMetrics.class, "delegate"));
        BusinessMetrics direct = new BusinessMetrics(registryA);
        assertNotNull(direct);
        assertNull(ReflectionTestUtils.getField(LitemallMetrics.class, "delegate"),
                "直接 new BusinessMetrics 不得触发门面绑定");

        LitemallMetrics.orderSubmit(body(0));
        assertEquals(0d, count(registryA, "litemall_order_submit_total", "result", "success"));
    }

    // ---------- Spring 容器生命周期：@PostConstruct 绑定 / @PreDestroy 解绑 ----------

    @Configuration
    static class LifecycleConfig {
        @Bean
        public SimpleMeterRegistry simpleMeterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        public BusinessMetrics businessMetrics(ObjectProvider<MeterRegistry> registryProvider) {
            return new BusinessMetrics(registryProvider.getIfAvailable());
        }
    }

    @Test
    public void springContainerBindsOnPostConstructAndUnbindsOnPreDestroy() {
        AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext(LifecycleConfig.class);
        try {
            BusinessMetrics bean = ctx.getBean(BusinessMetrics.class);
            SimpleMeterRegistry registry = ctx.getBean(SimpleMeterRegistry.class);

            assertSame(bean, ReflectionTestUtils.getField(LitemallMetrics.class, "delegate"),
                    "@PostConstruct 后门面委托必须是容器里那一个 BusinessMetrics 实例");

            Counter submitSuccess = registry.find("litemall_order_submit_total")
                    .tag("result", "success").counter();
            assertNotNull(submitSuccess);
            Map<String, Object> startupResult = body(0);
            assertSame(startupResult, LitemallMetrics.orderSubmit(startupResult),
                    "门面返回值应为传入的 result 引用");
            // 注意：直接断言计数 +1（此时经门面应已转发到容器的 registry）
            assertEquals(1d, registry.find("litemall_order_submit_total")
                    .tag("result", "success").counter().count(), "容器启动后门面应已接通");

            // 取一份稳定的 Counter 引用，避免 registry 随容器关闭而不可用
            Counter timeoutSkipped = registry.find("litemall_order_timeout_cancel_total")
                    .tag("result", "skipped").counter();
            Counter rateLimited = registry.find("litemall_rate_limit_rejected_total")
                    .tag("rule", "global").counter();
            assertNotNull(timeoutSkipped);
            assertNotNull(rateLimited);
            double timeoutBefore = timeoutSkipped.count();
            double rateBefore = rateLimited.count();

            ctx.close();

            assertNull(ReflectionTestUtils.getField(LitemallMetrics.class, "delegate"),
                    "@PreDestroy 后门面委托必须被清空");

            // 容器关闭后调用门面：不抛异常、不产生计数
            Map<String, Object> result = body(0);
            assertSame(result, LitemallMetrics.orderSubmit(result));
            assertSame(result, LitemallMetrics.payNotify(result));
            assertSame(result, LitemallMetrics.refund(result));
            LitemallMetrics.orderTimeoutCancel("skipped");
            LitemallMetrics.rateLimited("global");
            LitemallMetrics.scheduledJob("db_backup", true);
            assertEquals(timeoutBefore, timeoutSkipped.count(), "容器销毁后门面必须恢复 no-op");
            assertEquals(rateBefore, rateLimited.count(), "容器销毁后门面必须恢复 no-op");
        } finally {
            if (ctx.isActive()) {
                ctx.close();
            }
            LitemallMetrics.clear();
        }
    }

    @Test
    public void springContainerWithoutMeterRegistryStillBindsNoOpDelegateAndNeverThrows() {
        AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
        ctx.registerBean(BusinessMetrics.class, () -> new BusinessMetrics((MeterRegistry) null));
        ctx.refresh();
        try {
            BusinessMetrics bean = ctx.getBean(BusinessMetrics.class);
            assertSame(bean, ReflectionTestUtils.getField(LitemallMetrics.class, "delegate"));
            assertFalse(ReflectionTestUtils.getField(LitemallMetrics.class, "delegate") == null);

            Map<String, Object> result = body(0);
            assertSame(result, LitemallMetrics.orderSubmit(result));
            LitemallMetrics.scheduledJob("order_comment", true);
            LitemallMetrics.orderTimeoutCancel("success");
        } finally {
            ctx.close();
            LitemallMetrics.clear();
        }
        assertNull(ReflectionTestUtils.getField(LitemallMetrics.class, "delegate"));
    }
}
