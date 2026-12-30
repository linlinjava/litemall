package org.linlinjava.litemall.wx.web;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.monitor.BusinessMetrics;
import org.linlinjava.litemall.core.monitor.LitemallMetrics;
import org.linlinjava.litemall.wx.service.WxOrderService;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * 下单/支付回调埋点验收：
 * 1) 控制器只包一层，返回值必须是 service 返回的原对象引用；
 * 2) 指标落在正确指标名与 result 标签上；
 * 3) 未注入 BusinessMetrics 时控制器行为不变。
 */
public class WxOrderControllerMetricsAcceptanceTest {

    private static class StubWxOrderService extends WxOrderService {
        Object submitResult;
        Object payNotifyResult;

        @Override
        public Object submit(Integer userId, String body) {
            return submitResult;
        }

        @Override
        public Object payNotify(javax.servlet.http.HttpServletRequest request,
                                javax.servlet.http.HttpServletResponse response) {
            return payNotifyResult;
        }
    }

    private SimpleMeterRegistry registry;
    private BusinessMetrics metrics;
    private StubWxOrderService stubService;
    private WxOrderController controller;

    @BeforeEach
    public void setUp() {
        LitemallMetrics.clear();
        registry = new SimpleMeterRegistry();
        metrics = new BusinessMetrics(registry);
        stubService = new StubWxOrderService();
        controller = new WxOrderController();
        ReflectionTestUtils.setField(controller, "wxOrderService", stubService);
        LitemallMetrics.bind(metrics);
    }

    @AfterEach
    public void tearDown() {
        // 解绑指标委托，避免污染同 JVM 其他测试
        LitemallMetrics.unbind(metrics);
    }

    private static Map<String, Object> body(int errno) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("errno", errno);
        map.put("errmsg", "msg");
        return map;
    }

    private double count(String name, String result) {
        Counter c = registry.find(name).tag("result", result).counter();
        return c == null ? -1d : c.count();
    }

    @Test
    public void submitRecordsSuccessRejectedErrorAndReturnsSameReference() {
        Map<String, Object> success = body(0);
        Map<String, Object> rejected = body(501);
        Map<String, Object> error = body(502);

        stubService.submitResult = success;
        assertSame(success, controller.submit(1, "{}"));
        stubService.submitResult = rejected;
        assertSame(rejected, controller.submit(1, "{}"));
        stubService.submitResult = error;
        assertSame(error, controller.submit(1, "{}"));

        assertEquals(1d, count("litemall_order_submit_total", "success"));
        assertEquals(1d, count("litemall_order_submit_total", "rejected"));
        assertEquals(1d, count("litemall_order_submit_total", "error"));
    }

    @Test
    public void payNotifyRecordsSuccessAndFailAndReturnsSameReference() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/wx/order/pay-notify");
        MockHttpServletResponse response = new MockHttpServletResponse();

        Map<String, Object> success = body(0);
        stubService.payNotifyResult = success;
        assertSame(success, controller.payNotify(request, response));

        Map<String, Object> error = body(502);
        stubService.payNotifyResult = error;
        assertSame(error, controller.payNotify(request, response));

        stubService.payNotifyResult = "plain-text-response";
        assertSame("plain-text-response", controller.payNotify(request, response));

        assertEquals(1d, count("litemall_pay_notify_total", "success"));
        assertEquals(2d, count("litemall_pay_notify_total", "fail"));
    }

    @Test
    public void controllerWorksWithoutBusinessMetrics() {
        LitemallMetrics.clear();
        WxOrderController bare = new WxOrderController();
        ReflectionTestUtils.setField(bare, "wxOrderService", stubService);
        Map<String, Object> result = body(0);
        stubService.submitResult = result;
        stubService.payNotifyResult = result;

        assertSame(result, bare.submit(1, "{}"));
        assertSame(result, bare.payNotify(new MockHttpServletRequest(), new MockHttpServletResponse()));
        assertEquals(0d, count("litemall_order_submit_total", "success"));
        assertEquals(0d, count("litemall_pay_notify_total", "success"));
    }
}
