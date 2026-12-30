package org.linlinjava.litemall.core.config;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 请求级 traceId 过滤器。
 *
 * 为每个 HTTP 请求分配一个 traceId 并写入日志上下文（MDC，key=traceId），
 * 同时通过响应头 X-Request-Id 回传给调用方：
 * - 上游已带合法 X-Request-Id（8~64 位字母/数字/下划线/连字符）时沿用，便于链路串联；
 * - 缺失或格式不合法时重新生成，避免把包含换行等非法字符的外部输入写进日志（日志注入）；
 * - 请求结束后清理 MDC，防止线程池复用把上一次请求的 traceId 带给下一次请求。
 *
 * 优先级设为最高，保证安全头、限流拒绝（429）等更早返回的响应也能带上 traceId。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter implements Filter {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "traceId";

    /** 只允许字母、数字、下划线、连字符，长度 8~64：足以覆盖常见请求 ID，同时排除换行/空白等日志注入字符 */
    private static final Pattern VALID_TRACE_ID = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String traceId = resolveTraceId(httpRequest.getHeader(HEADER));
        MDC.put(MDC_KEY, traceId);
        httpResponse.setHeader(HEADER, traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    private static String resolveTraceId(String incoming) {
        if (incoming != null && VALID_TRACE_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString().replace("-", "");
    }
}
