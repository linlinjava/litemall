package org.linlinjava.litemall.core.config;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.monitor.LitemallMetrics;
import org.linlinjava.litemall.core.security.RateLimiter;
import org.linlinjava.litemall.core.util.IpUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 接口限流过滤器：基于内存令牌桶（{@link RateLimiter}）按可信客户端 IP 限速，
 * 在请求进入业务逻辑前拦截高频刷接口行为（撞库、短信轰炸、爬虫与恶意刷单）。
 *
 * 双层限速：
 * - 敏感接口（登录/注册/验证码/改密/绑定手机/优惠券兑换码）：同一 IP 跨这些入口共享一个
 *   独立桶，默认每分钟 10 次，比全局限速更严格；
 * - 其余接口：同一 IP 默认每秒 20 次、突发上限 40 次。
 *
 * 关键设计点：
 * - 客户端 IP 使用 IpUtil.getTrustedClientIp，伪造 X-Forwarded-For 无法绕过或嫁祸；
 * - 超限返回 HTTP 429 + errno 429 + Retry-After（秒），与既有 JSON 错误体格式一致；
 * - CORS 预检（OPTIONS）不计数；静态资源交付（/wx/storage/fetch/）与 actuator
 *   探针豁免，避免页面批量加载图片与容器探活被误限；
 * - 与 LoginGuard（登录窗口计数/账号锁定）、CaptchaCodeManager（短信 IP/手机号
 *   频控）构成纵深防御：本过滤器管接口总量，后者管业务语义。
 *
 * 开关与阈值：litemall.security.rate-limit.*（见 application-core.yml）。
 * 注意：内存态计数适用于单实例部署；多实例部署需替换为 Redis 等共享存储。
 */
@Component
@Order(2)
public class RateLimitFilter implements Filter {

    private static final Log logger = LogFactory.getLog(RateLimitFilter.class);

    /** HTTP 429 Too Many Requests（servlet API 未提供该常量） */
    private static final int SC_TOO_MANY_REQUESTS = 429;

    /** 敏感接口：认证凭据、验证码与优惠券兑换码相关入口，适用更严格的独立限速 */
    private static final Set<String> SENSITIVE_PATHS = new HashSet<>(Arrays.asList(
            "/admin/auth/login",
            "/wx/auth/login",
            "/wx/auth/login_by_weixin",
            "/wx/auth/register",
            "/wx/auth/regCaptcha",
            "/wx/auth/captcha",
            "/wx/auth/reset",
            "/wx/auth/resetPhone",
            "/wx/auth/bindPhone",
            // 兑换码为可枚举字符串，独立严限防止暴力猜码套取优惠券
            "/wx/coupon/exchange"
    ));

    /** 豁免前缀：静态资源交付与运维探针不参与业务限流 */
    private static final String[] EXEMPT_PREFIXES = {
            "/wx/storage/fetch/",
            "/actuator/"
    };

    @Value("${litemall.security.rate-limit.enabled:true}")
    private boolean enabled;

    /** 普通接口令牌补充速率（次/秒） */
    @Value("${litemall.security.rate-limit.global-per-second:20}")
    private double globalPerSecond;

    /** 普通接口突发上限（桶容量） */
    @Value("${litemall.security.rate-limit.global-burst:40}")
    private int globalBurst;

    /** 敏感接口每分钟上限（跨敏感入口共享） */
    @Value("${litemall.security.rate-limit.sensitive-per-minute:10}")
    private int sensitivePerMinute;

    @Autowired
    private RateLimiter rateLimiter;

    public RateLimitFilter() {
    }

    /** 测试用构造：显式注入限流器与阈值 */
    RateLimitFilter(RateLimiter rateLimiter, boolean enabled,
                    double globalPerSecond, int globalBurst, int sensitivePerMinute) {
        this.rateLimiter = rateLimiter;
        this.enabled = enabled;
        this.globalPerSecond = globalPerSecond;
        this.globalBurst = globalBurst;
        this.sensitivePerMinute = sensitivePerMinute;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!enabled || !(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // CORS 预检不携带业务语义，不计数直接放行
        if ("OPTIONS".equalsIgnoreCase(httpRequest.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        String uri = httpRequest.getRequestURI();
        for (String prefix : EXEMPT_PREFIXES) {
            if (uri.startsWith(prefix)) {
                chain.doFilter(request, response);
                return;
            }
        }

        // 安全限速场景使用可信客户端 IP，防止伪造代理头
        String clientIp = IpUtil.getTrustedClientIp(httpRequest);
        if (clientIp == null || clientIp.isEmpty()) {
            clientIp = "unknown";
        }

        // 敏感接口独立桶：先于全局桶判定，命中即拒绝
        if (SENSITIVE_PATHS.contains(uri)) {
            long wait = rateLimiter.tryAcquire("sensitive|" + clientIp,
                    sensitivePerMinute / 60.0, Math.max(1, sensitivePerMinute));
            if (wait > 0) {
                reject(httpResponse, clientIp, uri, wait, "sensitive");
                return;
            }
        }

        long wait = rateLimiter.tryAcquire("global|" + clientIp, globalPerSecond, globalBurst);
        if (wait > 0) {
            reject(httpResponse, clientIp, uri, wait, "global");
            return;
        }

        chain.doFilter(request, response);
    }

    /**
     * 拒绝请求：HTTP 429 + Retry-After + 与全站一致的 JSON 错误体。
     * 日志用 debug 级别，避免攻击高峰期逐请求刷屏。
     */
    private void reject(HttpServletResponse response, String clientIp, String uri, long waitMillis, String rule)
            throws IOException {
        LitemallMetrics.rateLimited(rule);
        int retryAfterSeconds = (int) Math.max(1, (waitMillis + 999) / 1000);
        logger.debug("接口限流拦截: ip=" + clientIp + ", uri=" + uri + ", retryAfter=" + retryAfterSeconds + "s");
        response.setStatus(SC_TOO_MANY_REQUESTS);
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"errno\":429,\"errmsg\":\"请求过于频繁，请稍后再试\",\"data\":null}");
    }
}