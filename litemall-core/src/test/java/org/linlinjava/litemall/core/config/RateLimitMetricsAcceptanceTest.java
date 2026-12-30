package org.linlinjava.litemall.core.config;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.monitor.BusinessMetrics;
import org.linlinjava.litemall.core.monitor.LitemallMetrics;
import org.linlinjava.litemall.core.security.RateLimiter;
import org.linlinjava.litemall.core.util.IpUtil;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 限流埋点验收：触发 429 时按命中的桶记录 rule=global / rule=sensitive，
 * 且埋点不改变既有 429 响应行为；未绑定 BusinessMetrics 时过滤器仍正常。
 */
public class RateLimitMetricsAcceptanceTest {

    private final long[] clock = {1_000_000L};
    private SimpleMeterRegistry registry;
    private BusinessMetrics metrics;

    @BeforeEach
    public void setUp() {
        LitemallMetrics.clear();
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
        registry = new SimpleMeterRegistry();
        metrics = new BusinessMetrics(registry);
    }

    @AfterEach
    public void tearDown() {
        // 清除本用例绑定的指标委托，避免影响同 JVM 后续测试
        LitemallMetrics.clear();
        // 还原 IpUtil 默认口径，避免影响同 JVM 后续测试
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
    }

    private RateLimitFilter newFilter(boolean withMetrics) {
        RateLimitFilter filter = new RateLimitFilter(new RateLimiter(() -> clock[0]), true, 20, 40, 10);
        if (withMetrics) {
            LitemallMetrics.bind(metrics);
        } else {
            LitemallMetrics.clear();
        }
        return filter;
    }

    private static MockHttpServletRequest request(String method, String uri, String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(ip);
        return request;
    }

    private static MockHttpServletResponse doFilter(RateLimitFilter filter, MockHttpServletRequest request)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private double ruleCount(String rule) {
        if (registry.find("litemall_rate_limit_rejected_total").tag("rule", rule).counter() == null) {
            return 0d;
        }
        return registry.find("litemall_rate_limit_rejected_total").tag("rule", rule).counter().count();
    }

    @Test
    public void globalLimitExceededRecordsGlobalRule() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 40; i++) {
            MockHttpServletResponse ok = doFilter(filter, request("GET", "/wx/goods/list", "203.0.113.50"));
            assertEquals(200, ok.getStatus(), "突发容量内应放行");
        }
        assertEquals(0d, ruleCount("global"), "放行请求不得计为限流");

        MockHttpServletResponse rejected = doFilter(filter, request("GET", "/wx/goods/list", "203.0.113.50"));
        assertEquals(429, rejected.getStatus());
        assertEquals("1", rejected.getHeader("Retry-After"));
        assertEquals(1d, ruleCount("global"), "普通接口超限应记 rule=global");
        assertEquals(0d, ruleCount("sensitive"), "普通接口超限不得污染 sensitive");
    }

    @Test
    public void sensitiveLimitExceededRecordsSensitiveRule() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 10; i++) {
            MockHttpServletResponse ok = doFilter(filter, request("POST", "/wx/auth/login", "203.0.113.51"));
            assertEquals(200, ok.getStatus());
        }
        MockHttpServletResponse rejected = doFilter(filter, request("POST", "/wx/auth/login", "203.0.113.51"));
        assertEquals(429, rejected.getStatus());
        assertEquals(1d, ruleCount("sensitive"), "敏感接口超限应记 rule=sensitive");
        assertEquals(0d, ruleCount("global"), "敏感桶命中先于全局桶，不得同时记 global");

        // 敏感桶命中不影响普通接口（埋点不得改变放行判定）
        MockHttpServletResponse normal = doFilter(filter, request("GET", "/wx/goods/list", "203.0.113.51"));
        assertEquals(200, normal.getStatus());
    }

    @Test
    public void couponExchangeRejectionRecordsSensitiveRule() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 5; i++) {
            doFilter(filter, request("POST", "/wx/auth/regCaptcha", "203.0.113.52"));
        }
        for (int i = 0; i < 5; i++) {
            doFilter(filter, request("POST", "/wx/coupon/exchange", "203.0.113.52"));
        }
        MockHttpServletResponse rejected = doFilter(filter, request("POST", "/wx/coupon/exchange", "203.0.113.52"));
        assertEquals(429, rejected.getStatus());
        assertEquals(1d, ruleCount("sensitive"));
        assertEquals(0d, ruleCount("global"));
    }

    @Test
    public void filterWorksWithoutBusinessMetricsBean() throws Exception {
        RateLimitFilter filter = newFilter(false);
        for (int i = 0; i < 40; i++) {
            doFilter(filter, request("GET", "/wx/goods/list", "203.0.113.53"));
        }
        MockHttpServletResponse rejected = doFilter(filter, request("GET", "/wx/goods/list", "203.0.113.53"));
        assertEquals(429, rejected.getStatus(), "未注入指标组件时限流行为必须不变");
        assertEquals(0d, ruleCount("global"), "未注入时不应产生计数");
    }

    @Test
    public void allowedRequestNeverIncrementsAnyRule() throws Exception {
        RateLimitFilter filter = newFilter(true);
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request("GET", "/wx/goods/list", "203.0.113.54"), new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest());
        assertEquals(0d, ruleCount("global"), "放行请求不得计入限流指标");
        assertEquals(0d, ruleCount("sensitive"));
    }
}
