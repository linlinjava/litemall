package org.linlinjava.litemall.core.config;

import org.linlinjava.litemall.core.util.IpUtil;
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

/**
 * 安全响应头过滤器。
 *
 * 为所有响应统一附加基础安全头：
 * - X-Content-Type-Options: nosniff —— 禁止浏览器 MIME 嗅探，防止上传内容被当作脚本执行；
 * - X-Frame-Options: DENY —— 禁止页面被 iframe 嵌套，防点击劫持（管理端登录态操作尤其敏感）；
 * - Referrer-Policy: strict-origin-when-cross-origin —— 跨站跳转仅携带来源站点，不泄露完整 URL（可能含令牌/单号）；
 * - Strict-Transport-Security: max-age=31536000 —— 仅在 HTTPS 语境下附加（HSTS），
 *   告知浏览器一年内强制以 HTTPS 访问本站，防 SSL 剥离/降级攻击。
 *   HTTP 响应不附加该头（规范禁止，且明文传输下该头本身可被篡改）；
 * - Content-Security-Policy-Report-Only —— 内容安全策略预演，仅报告不拦截：
 *   先以观察模式暴露违规（如内联脚本/外链资源），确认无正常功能误伤后再评估收紧为强制策略。
 *
 * 不设置 Cache-Control：存储接口输出的图片等静态资源仍需浏览器缓存。
 */
@Component
@Order(0)
public class SecurityHeadersFilter implements Filter {

    /** HSTS 有效期：一年（秒）。不加 includeSubDomains，避免影响同域其他子站点的 HTTP 服务 */
    private static final String HSTS_VALUE = "max-age=31536000";

    /**
     * 内容安全策略（仅报告模式）。管理端为单页应用，样式存在内联用法，先观察违规再收紧；
     * frame-ancestors 'none' 与 X-Frame-Options: DENY 口径一致。
     */
    public static final String CSP_REPORT_ONLY = "default-src 'self'; img-src 'self' data: blob:; "
            + "style-src 'self' 'unsafe-inline'; script-src 'self'; object-src 'none'; "
            + "base-uri 'self'; frame-ancestors 'none'";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (response instanceof HttpServletResponse) {
            HttpServletResponse httpResponse = (HttpServletResponse) response;
            httpResponse.setHeader("X-Content-Type-Options", "nosniff");
            httpResponse.setHeader("X-Frame-Options", "DENY");
            httpResponse.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
            httpResponse.setHeader("Content-Security-Policy-Report-Only", CSP_REPORT_ONLY);
            if (request instanceof HttpServletRequest && isHttps((HttpServletRequest) request)) {
                httpResponse.setHeader("Strict-Transport-Security", HSTS_VALUE);
            }
        }
        chain.doFilter(request, response);
    }

    /**
     * 判断请求是否处于 HTTPS 语境：
     * - 容器直连 TLS（request.isSecure()）；
     * - 或反向代理终结 TLS：仅当 TCP 直连地址在可信代理列表内时，
     *   才采信 X-Forwarded-Proto（取最左一跳即原始客户端协议），
     *   防止客户端伪造该头诱导下发 HSTS。
     */
    private static boolean isHttps(HttpServletRequest request) {
        if (request.isSecure()) {
            return true;
        }
        String proto = request.getHeader("X-Forwarded-Proto");
        if (proto == null || proto.isEmpty()) {
            return false;
        }
        if (!IpUtil.isTrustedProxy(request.getRemoteAddr())) {
            return false;
        }
        String firstHop = proto.split(",")[0].trim();
        return "https".equalsIgnoreCase(firstHop);
    }
}