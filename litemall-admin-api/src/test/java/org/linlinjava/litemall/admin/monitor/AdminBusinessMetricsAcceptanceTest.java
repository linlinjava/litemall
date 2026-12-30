package org.linlinjava.litemall.admin.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.admin.job.CouponJob;
import org.linlinjava.litemall.admin.job.DbJob;
import org.linlinjava.litemall.admin.job.OrderJob;
import org.linlinjava.litemall.admin.service.AdminAftersaleService;
import org.linlinjava.litemall.admin.service.AdminOrderService;
import org.linlinjava.litemall.admin.web.AdminAftersaleController;
import org.linlinjava.litemall.admin.web.AdminOrderController;
import org.linlinjava.litemall.core.monitor.BusinessMetrics;
import org.linlinjava.litemall.core.monitor.LitemallMetrics;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.db.domain.LitemallAftersale;
import org.linlinjava.litemall.db.domain.LitemallCoupon;
import org.linlinjava.litemall.db.domain.LitemallCouponUser;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.service.LitemallCouponService;
import org.linlinjava.litemall.db.service.LitemallCouponUserService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 管理端埋点验收（控制器退款 + 四个定时任务）：
 * 成功/失败分别落正确 result 标签，异常原样抛出不被埋点吞掉，
 * 返回值原引用透传；未绑定 BusinessMetrics 时既有行为不变。
 */
public class AdminBusinessMetricsAcceptanceTest {

    private SimpleMeterRegistry registry;
    private BusinessMetrics metrics;

    @BeforeEach
    public void setUp() {
        LitemallMetrics.clear();
        registry = new SimpleMeterRegistry();
        metrics = new BusinessMetrics(registry);
        Map<String, String> configs = new HashMap<String, String>();
        configs.put(SystemConfig.LITEMALL_ORDER_UNCONFIRM, "7");
        configs.put(SystemConfig.LITEMALL_ORDER_COMMENT, "7");
        SystemConfig.setConfigs(configs);
    }

    @AfterEach
    public void tearDown() {
        // 清除本用例绑定的指标委托，避免用例间互相污染
        LitemallMetrics.clear();
    }

    private static Map<String, Object> body(int errno) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("errno", errno);
        map.put("errmsg", "msg");
        return map;
    }

    private double count(String name, String... tags) {
        Counter c = registry.find(name).tags(tags).counter();
        return c == null ? -1d : c.count();
    }

    // ---------- 控制器退款 ----------

    private static class StubAdminOrderService extends AdminOrderService {
        Object result;

        @Override
        public Object refund(String body) {
            return result;
        }
    }

    private static class StubAdminAftersaleService extends AdminAftersaleService {
        Object result;

        @Override
        public Object refund(Integer aftersaleId) {
            return result;
        }
    }

    @Test
    public void adminOrderRefundRecordsResultAndReturnsSameReference() {
        StubAdminOrderService stub = new StubAdminOrderService();
        AdminOrderController controller = new AdminOrderController();
        ReflectionTestUtils.setField(controller, "adminOrderService", stub);
        LitemallMetrics.bind(metrics);

        Map<String, Object> ok = body(0);
        stub.result = ok;
        assertSame(ok, controller.refund("{}"));

        Map<String, Object> fail = body(702);
        stub.result = fail;
        assertSame(fail, controller.refund("{}"));

        assertEquals(1d, count("litemall_refund_total", "result", "success"));
        assertEquals(1d, count("litemall_refund_total", "result", "fail"));
    }

    @Test
    public void adminAftersaleRefundRecordsResultAndReturnsSameReference() {
        StubAdminAftersaleService stub = new StubAdminAftersaleService();
        AdminAftersaleController controller = new AdminAftersaleController();
        ReflectionTestUtils.setField(controller, "adminAftersaleService", stub);
        LitemallMetrics.bind(metrics);

        LitemallAftersale aftersale = new LitemallAftersale();
        aftersale.setId(9);

        Map<String, Object> ok = body(0);
        stub.result = ok;
        assertSame(ok, controller.refund(aftersale));

        Map<String, Object> fail = body(505);
        stub.result = fail;
        assertSame(fail, controller.refund(aftersale));

        assertEquals(1d, count("litemall_refund_total", "result", "success"));
        assertEquals(1d, count("litemall_refund_total", "result", "fail"));
    }

    @Test
    public void refundControllersWorkWithoutBusinessMetrics() {
        StubAdminOrderService orderStub = new StubAdminOrderService();
        Map<String, Object> ok = body(0);
        orderStub.result = ok;
        AdminOrderController controller = new AdminOrderController();
        ReflectionTestUtils.setField(controller, "adminOrderService", orderStub);

        assertSame(ok, controller.refund("{}"));
        assertEquals(0d, count("litemall_refund_total", "result", "success"));
    }

    // ---------- 定时任务 ----------

    private static class StubOrderService extends LitemallOrderService {
        RuntimeException failure;

        @Override
        public List<LitemallOrder> queryUnconfirm(int days) {
            if (failure != null) {
                throw failure;
            }
            return Collections.emptyList();
        }

        @Override
        public List<LitemallOrder> queryComment(int days) {
            if (failure != null) {
                throw failure;
            }
            return Collections.emptyList();
        }
    }

    @Test
    public void orderJobsRecordSuccessAndFailure() {
        StubOrderService orderService = new StubOrderService();
        OrderJob job = new OrderJob();
        ReflectionTestUtils.setField(job, "orderService", orderService);
        LitemallMetrics.bind(metrics);

        job.checkOrderUnconfirm();
        job.checkOrderComment();
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_unconfirm", "result", "success"));
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_comment", "result", "success"));

        orderService.failure = new IllegalStateException("db down");
        assertThrows(IllegalStateException.class, job::checkOrderUnconfirm, "异常必须原样抛出");
        assertThrows(IllegalStateException.class, job::checkOrderComment, "异常必须原样抛出");
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_unconfirm", "result", "fail"));
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "order_comment", "result", "fail"));
    }

    private static class StubCouponService extends LitemallCouponService {
        RuntimeException failure;

        @Override
        public List<LitemallCoupon> queryExpired() {
            if (failure != null) {
                throw failure;
            }
            return Collections.emptyList();
        }
    }

    private static class StubCouponUserService extends LitemallCouponUserService {
        @Override
        public List<LitemallCouponUser> queryExpired() {
            return Collections.emptyList();
        }
    }

    @Test
    public void couponJobRecordsSuccessAndFailure() {
        StubCouponService couponService = new StubCouponService();
        CouponJob job = new CouponJob();
        ReflectionTestUtils.setField(job, "couponService", couponService);
        ReflectionTestUtils.setField(job, "couponUserService", new StubCouponUserService());
        LitemallMetrics.bind(metrics);

        job.checkCouponExpired();
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "coupon_expired", "result", "success"));

        couponService.failure = new IllegalStateException("query failed");
        assertThrows(IllegalStateException.class, job::checkCouponExpired, "异常必须原样抛出");
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "coupon_expired", "result", "fail"));
    }

    @Test
    public void dbJobRecordsFailureAndRethrows() {
        DbJob job = new DbJob();
        // 空环境：取不到数据源 url，先于任何文件/备份动作抛 NPE（RuntimeException）
        ReflectionTestUtils.setField(job, "environment", new MockEnvironment());
        LitemallMetrics.bind(metrics);

        assertThrows(NullPointerException.class, job::backup, "失败必须原样抛出");
        assertEquals(1d, count("litemall_scheduled_job_total", "task", "db_backup", "result", "fail"));
        assertEquals(0d, count("litemall_scheduled_job_total", "task", "db_backup", "result", "success"));
    }

    @Test
    public void jobsWorkWithoutBusinessMetricsBean() {
        StubCouponService couponService = new StubCouponService();
        CouponJob job = new CouponJob();
        ReflectionTestUtils.setField(job, "couponService", couponService);
        ReflectionTestUtils.setField(job, "couponUserService", new StubCouponUserService());

        job.checkCouponExpired();
        assertEquals(0d, count("litemall_scheduled_job_total", "task", "coupon_expired", "result", "success"));

        DbJob dbJob = new DbJob();
        ReflectionTestUtils.setField(dbJob, "environment", new MockEnvironment());
        // 未注入指标组件时异常仍原样抛出，不被吞掉
        assertThrows(RuntimeException.class, dbJob::backup);
    }
}
