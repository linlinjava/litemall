package org.linlinjava.litemall.core.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.util.IpUtil;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 安全响应头过滤器测试：基础安全头与 CSP 报告模式头必须出现在响应中，且过滤链正常放行；
 * HSTS 仅在 HTTPS 语境（容器直连 TLS 或可信代理声明的 TLS）下附加。
 */
public class SecurityHeadersFilterTest {

    @BeforeEach
    public void resetTrustedProxies() {
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
    }

    @AfterEach
    public void restoreTrustedProxies() {
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
    }

    @Test
    public void securityHeadersAreSet() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("DENY", response.getHeader("X-Frame-Options"));
        assertEquals("strict-origin-when-cross-origin", response.getHeader("Referrer-Policy"));
        // 内容安全策略仅报告模式：下发观察头，不下发强制拦截头
        assertEquals(SecurityHeadersFilter.CSP_REPORT_ONLY,
                response.getHeader("Content-Security-Policy-Report-Only"));
        assertNull(response.getHeader("Content-Security-Policy"), "预演阶段不应启用强制 CSP");
        // 过滤链放行：请求到达链末端
        assertNotNull(chain.getRequest());
    }

    @Test
    public void headersDoNotOverrideExistingContentType() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/storage/fetch/1.png");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setContentType("image/png");
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals("image/png", response.getContentType());
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
    }

    @Test
    public void hstsAbsentOnPlainHttp() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/index/index");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertNull(response.getHeader("Strict-Transport-Security"),
                "HTTP 响应不应附加 HSTS");
    }

    @Test
    public void hstsOnDirectTls() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/auth/login");
        request.setSecure(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals("max-age=31536000", response.getHeader("Strict-Transport-Security"));
    }

    @Test
    public void hstsBehindTrustedProxy() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/auth/login");
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-Proto", "https");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals("max-age=31536000", response.getHeader("Strict-Transport-Security"),
                "可信代理声明的 HTTPS 应附加 HSTS");
    }

    @Test
    public void spoofedForwardedProtoFromUntrustedSourceIgnored() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/auth/login");
        request.setRemoteAddr("203.0.113.7");
        request.addHeader("X-Forwarded-Proto", "https");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertNull(response.getHeader("Strict-Transport-Security"),
                "不可信来源伪造的 X-Forwarded-Proto 不应触发 HSTS");
    }
}