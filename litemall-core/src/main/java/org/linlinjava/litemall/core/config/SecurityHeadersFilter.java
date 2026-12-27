package org.linlinjava.litemall.core.config;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 安全响应头过滤器。
 *
 * 为所有响应统一附加基础安全头：
 * - X-Content-Type-Options: nosniff —— 禁止浏览器 MIME 嗅探，防止上传内容被当作脚本执行；
 * - X-Frame-Options: DENY —— 禁止页面被 iframe 嵌套，防点击劫持（管理端登录态操作尤其敏感）；
 * - Referrer-Policy: strict-origin-when-cross-origin —— 跨站跳转仅携带来源站点，不泄露完整 URL（可能含令牌/单号）。
 *
 * 不设置 Cache-Control：存储接口输出的图片等静态资源仍需浏览器缓存。
 */
@Component
@Order(0)
public class SecurityHeadersFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (response instanceof HttpServletResponse) {
            HttpServletResponse httpResponse = (HttpServletResponse) response;
            httpResponse.setHeader("X-Content-Type-Options", "nosniff");
            httpResponse.setHeader("X-Frame-Options", "DENY");
            httpResponse.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        }
        chain.doFilter(request, response);
    }
}