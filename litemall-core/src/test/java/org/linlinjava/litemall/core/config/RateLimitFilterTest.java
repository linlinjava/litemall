package org.linlinjava.litemall.core.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.security.RateLimiter;
import org.linlinjava.litemall.core.util.IpUtil;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 接口限流过滤器测试：双层限速阈值、429 响应格式、按 IP 隔离、
 * 预检/豁免路径、开关、伪造代理头不生效与时间恢复。
 * 使用假时钟确定性模拟令牌补充，不依赖真实等待。
 */
public class RateLimitFilterTest {

    private final long[] clock = {1_000_000L};

    @BeforeEach
    public void resetTrustedProxies() {
        // 固定可信代理口径，避免其他测试修改静态状态造成串扰
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
    }

    private RateLimitFilter newFilter(boolean enabled) {
        return new RateLimitFilter(new RateLimiter(() -> clock[0]), enabled, 20, 40, 10);
    }

    private static MockHttpServletRequest request(String method, String uri, String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(ip);
        return request;
    }

    /** 发起一次请求，返回响应；chain 为本次请求新建，用于判定是否放行 */
    private static MockHttpServletResponse doFilter(RateLimitFilter filter, MockHttpServletRequest request)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private static boolean passed(RateLimitFilter filter, MockHttpServletRequest request) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return chain.getRequest() != null;
    }

    @Test
    public void normalRequestPassesThrough() throws Exception {
        RateLimitFilter filter = newFilter(true);
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/wx/goods/list", "203.0.113.1"), response, chain);
        assertNotNull(chain.getRequest(), "正常请求应放行");
        assertEquals(200, response.getStatus());
    }

    @Test
    public void globalBurstExceededReturns429() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 40; i++) {
            assertTrue(passed(filter, request("GET", "/wx/goods/list", "203.0.113.1")),
                    "突发容量内第 " + (i + 1) + " 次应放行");
        }
        MockHttpServletRequest rejected = request("GET", "/wx/goods/list", "203.0.113.1");
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(rejected, response, chain);
        assertNull(chain.getRequest(), "超限请求不应进入业务链");
        assertEquals(429, response.getStatus());
        assertEquals("1", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("\"errno\":429"));
        assertTrue(response.getContentType().contains("application/json"));
    }

    @Test
    public void sensitiveEndpointHasStricterLimit() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 10; i++) {
            assertTrue(passed(filter, request("POST", "/wx/auth/login", "203.0.113.2")));
        }
        MockHttpServletResponse response = doFilter(filter, request("POST", "/wx/auth/login", "203.0.113.2"));
        assertEquals(429, response.getStatus(), "敏感接口第 11 次应被限流");
        // 敏感桶耗尽不影响普通接口（全局桶仍有余额）
        assertTrue(passed(filter, request("GET", "/wx/goods/list", "203.0.113.2")));
    }

    @Test
    public void sensitiveBudgetSharedAcrossEndpoints() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 5; i++) {
            assertTrue(passed(filter, request("POST", "/wx/auth/regCaptcha", "203.0.113.3")));
        }
        for (int i = 0; i < 5; i++) {
            assertTrue(passed(filter, request("POST", "/wx/auth/captcha", "203.0.113.3")));
        }
        MockHttpServletResponse response = doFilter(filter, request("POST", "/wx/auth/login", "203.0.113.3"));
        assertEquals(429, response.getStatus(), "敏感入口共享同一预算，跨入口累计超限应被限流");
    }

    @Test
    public void limitIsPerIp() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 40; i++) {
            passed(filter, request("GET", "/wx/goods/list", "203.0.113.4"));
        }
        assertEquals(429, doFilter(filter, request("GET", "/wx/goods/list", "203.0.113.4")).getStatus());
        assertTrue(passed(filter, request("GET", "/wx/goods/list", "203.0.113.5")), "其他 IP 不受影响");
    }

    @Test
    public void optionsPreflightIsNotCounted() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 50; i++) {
            assertTrue(passed(filter, request("OPTIONS", "/wx/auth/login", "203.0.113.6")),
                    "CORS 预检不应计数");
        }
    }

    @Test
    public void storageFetchIsExempt() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 50; i++) {
            assertTrue(passed(filter, request("GET", "/wx/storage/fetch/img-" + i + ".png", "203.0.113.7")),
                    "静态资源交付不应被限流");
        }
    }

    @Test
    public void actuatorIsExempt() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 50; i++) {
            assertTrue(passed(filter, request("GET", "/actuator/health", "203.0.113.8")),
                    "运维探针不应被限流");
        }
    }

    @Test
    public void disabledFilterPassesEverything() throws Exception {
        RateLimitFilter filter = newFilter(false);
        for (int i = 0; i < 100; i++) {
            assertTrue(passed(filter, request("POST", "/wx/auth/login", "203.0.113.9")),
                    "关闭开关后不应限流");
        }
    }

    @Test
    public void spoofedXffCannotBypassLimit() throws Exception {
        RateLimitFilter filter = newFilter(true);
        // 直连地址不可信：每次伪造不同 XFF 也不得改变限流 key
        for (int i = 0; i < 40; i++) {
            MockHttpServletRequest request = request("GET", "/wx/goods/list", "203.0.113.10");
            request.addHeader("x-forwarded-for", "10.9.9." + (i % 250 + 1));
            assertTrue(passed(filter, request));
        }
        MockHttpServletRequest rejected = request("GET", "/wx/goods/list", "203.0.113.10");
        rejected.addHeader("x-forwarded-for", "10.8.8.8");
        assertEquals(429, doFilter(filter, rejected).getStatus(), "伪造 XFF 不应绕过按直连 IP 的限速");
    }

    @Test
    public void trustedProxyResolvesRealClientIp() throws Exception {
        RateLimitFilter filter = newFilter(true);
        // 直连来自可信代理（回环），按 XFF 最右回溯取真实客户端 IP
        for (int i = 0; i < 40; i++) {
            MockHttpServletRequest request = request("GET", "/wx/goods/list", "127.0.0.1");
            request.addHeader("x-forwarded-for", "198.51.100.7");
            assertTrue(passed(filter, request));
        }
        MockHttpServletRequest exhausted = request("GET", "/wx/goods/list", "127.0.0.1");
        exhausted.addHeader("x-forwarded-for", "198.51.100.7");
        assertEquals(429, doFilter(filter, exhausted).getStatus());

        MockHttpServletRequest otherClient = request("GET", "/wx/goods/list", "127.0.0.1");
        otherClient.addHeader("x-forwarded-for", "198.51.100.8");
        assertTrue(passed(filter, otherClient), "代理后不同客户端应各自独立限速");
    }

    @Test
    public void sensitiveBudgetRecoversAfterRefill() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 10; i++) {
            assertTrue(passed(filter, request("POST", "/wx/auth/login", "203.0.113.11")));
        }
        assertEquals(429, doFilter(filter, request("POST", "/wx/auth/login", "203.0.113.11")).getStatus());
        clock[0] += 60_000;
        assertTrue(passed(filter, request("POST", "/wx/auth/login", "203.0.113.11")),
                "一分钟窗口过后敏感预算应恢复");
    }

    @Test
    public void couponExchangeSharesSensitiveBudget() throws Exception {
        RateLimitFilter filter = newFilter(true);
        for (int i = 0; i < 5; i++) {
            assertTrue(passed(filter, request("POST", "/wx/auth/login", "203.0.113.12")));
        }
        for (int i = 0; i < 5; i++) {
            assertTrue(passed(filter, request("POST", "/wx/coupon/exchange", "203.0.113.12")),
                    "敏感预算内兑换请求应放行");
        }
        assertEquals(429, doFilter(filter, request("POST", "/wx/coupon/exchange", "203.0.113.12")).getStatus(),
                "兑换码接口与登录共享敏感预算，累计超限应被限流，防暴力猜码");
        // 敏感桶耗尽不影响普通接口
        assertTrue(passed(filter, request("GET", "/wx/coupon/list", "203.0.113.12")));
    }
}