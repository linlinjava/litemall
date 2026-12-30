package org.linlinjava.litemall.core.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * traceId 过滤器测试：合法入站值沿用，非法/缺失值重新生成，响应头与日志上下文一致，
 * 请求结束（含异常）后必须清理 MDC，避免线程复用串 traceId。
 */
public class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @AfterEach
    public void clearMdc() {
        MDC.clear();
    }

    @Test
    public void reusesValidIncomingTraceId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/order/list");
        request.addHeader(TraceIdFilter.HEADER, "req-abcdef12");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInChain = new AtomicReference<>();
        FilterChain chain = (req, res) -> mdcInChain.set(MDC.get(TraceIdFilter.MDC_KEY));

        filter.doFilter(request, response, chain);

        assertEquals("req-abcdef12", mdcInChain.get(), "链内 MDC 应携带入站 traceId");
        assertEquals("req-abcdef12", response.getHeader(TraceIdFilter.HEADER));
        assertEquals(1, response.getHeaders(TraceIdFilter.HEADER).size(), "响应头只应出现一次");
    }

    @Test
    public void replacesInvalidIncomingTraceId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/order/list");
        // 含换行的非法值必须被丢弃，防止日志注入
        request.addHeader(TraceIdFilter.HEADER, "bad\r\nX-Injected: 1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInChain = new AtomicReference<>();
        FilterChain chain = (req, res) -> mdcInChain.set(MDC.get(TraceIdFilter.MDC_KEY));

        filter.doFilter(request, response, chain);

        String issued = response.getHeader(TraceIdFilter.HEADER);
        assertTrue(issued.matches("^[0-9a-f]{32}$"), "非法入站值应被替换为新生成的 traceId");
        assertNotEquals("bad\r\nX-Injected: 1", issued);
        assertEquals(issued, mdcInChain.get(), "链内 MDC 应与响应头一致");
    }

    @Test
    public void replacesTooShortIncomingTraceId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/home/index");
        request.addHeader(TraceIdFilter.HEADER, "abc");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertTrue(response.getHeader(TraceIdFilter.HEADER).matches("^[0-9a-f]{32}$"));
    }

    @Test
    public void generatesTraceIdWhenAbsent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/home/index");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInChain = new AtomicReference<>();
        FilterChain chain = (req, res) -> mdcInChain.set(MDC.get(TraceIdFilter.MDC_KEY));

        filter.doFilter(request, response, chain);

        String issued = response.getHeader(TraceIdFilter.HEADER);
        assertTrue(issued.matches("^[0-9a-f]{32}$"));
        assertEquals(issued, mdcInChain.get());
    }

    @Test
    public void clearsMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/home/index");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertNull(MDC.get(TraceIdFilter.MDC_KEY), "请求结束后必须清理 MDC");
    }

    @Test
    public void clearsMdcWhenChainThrows() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wx/order/submit");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        assertThrows(IllegalStateException.class, () -> filter.doFilter(request, response, chain));

        assertNull(MDC.get(TraceIdFilter.MDC_KEY), "异常路径也必须清理 MDC");
        assertTrue(response.getHeader(TraceIdFilter.HEADER).matches("^[0-9a-f]{32}$"),
                "异常响应同样携带 traceId");
    }
}
