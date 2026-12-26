package org.linlinjava.litemall.core.config;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.cache.IpBlacklistManager;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.core.util.IpUtil;
import org.linlinjava.litemall.db.domain.LitemallIpBlacklist;
import org.linlinjava.litemall.db.service.LitemallIpBlacklistService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.time.LocalDateTime;
import java.util.Enumeration;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * SQL注入检测过滤器（回迁自 etm 并改良）。
 *
 * 职责：
 * 1. 拦截黑名单 IP 的请求（支持过期时间，过期自动放行）；
 * 2. 检测请求中的 SQL 注入特征：
 *    - 高置信特征（UNION 注入、恒真式、堆叠查询、时间盲注）：自动封禁 IP 并拒绝请求；
 *    - 中置信特征（注释符、关键字组合等）：仅记录告警日志放行，避免误封
 *      （正常内容可能包含 "--" 等字符；真正的注入由参数化查询 + Druid WallFilter 兜底）。
 *
 * 相对 etm 原实现的改良：
 * - 客户端 IP 改用 IpUtil.getTrustedClientIp，防止伪造 X-Forwarded-For 绕过/嫁祸；
 * - 去除全角字符正则与"特殊字符数量>10"两条高误判规则；
 * - password 参数不参与检测（密码内容任意，且经参数化查询不存在注入风险）；
 * - 黑名单缓存使用 ConcurrentHashMap；
 * - 封禁记录支持过期时间。
 *
 * 局限：仅检查 Query String 与表单参数，不读取 JSON 请求体
 * （JSON 注入由参数化查询与 WallFilter 防御）。
 *
 * 开关：系统配置 litemall_mall_ipblacklist（默认 false）。
 */
@Component
@Order(1)
public class SqlInjectionFilter implements Filter {

    private static final Log logger = LogFactory.getLog(SqlInjectionFilter.class);

    @Autowired
    private LitemallIpBlacklistService litemallIpBlacklistService;

    /**
     * 高置信 SQL 注入特征：命中即自动封禁 IP
     */
    private static final Pattern[] HIGH_CONFIDENCE_PATTERNS = {
        // UNION 注入
        Pattern.compile("(?i)union\\s+(all\\s+)?select"),
        // 恒真式注入
        Pattern.compile("(?i)(or|and)\\s+1\\s*=\\s*1"),
        Pattern.compile("(?i)or\\s+'\\s*=\\s*'"),
        // 堆叠查询
        Pattern.compile("(?i);\\s*(select|insert|update|delete|drop|exec|execute)\\b"),
        // 时间盲注
        Pattern.compile("(?i)(sleep\\s*\\(|benchmark\\s*\\()")
    };

    /**
     * 中置信特征：仅告警不封禁，避免误伤正常内容
     */
    private static final Pattern[] MEDIUM_CONFIDENCE_PATTERNS = {
        // SQL 注释
        Pattern.compile("(--|/\\*|\\*/)"),
        // SQL 关键字组合
        Pattern.compile("(?i)(select\\s+.*\\s+from|insert\\s+into|delete\\s+from|update\\s+.*\\s+set|drop\\s+table|exec\\s*\\(|execute\\s*\\()"),
        // 十六进制编码
        Pattern.compile("(?i)0x[0-9a-f]{6,}")
    };

    /**
     * 需要检测的请求参数名（不含 password：密码内容任意，不应触发封禁）
     */
    private static final String[] SUSPICIOUS_PARAMS = {
        "id", "page", "limit", "sort", "order", "search", "query", "keyword",
        "name", "username", "email", "phone", "address", "content"
    };

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        logger.info("SQL注入检测过滤器初始化");
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!SystemConfig.supportIpBlacklist()) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // CORS 预检请求不携带业务参数，直接放行
        if ("OPTIONS".equalsIgnoreCase(httpRequest.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        // 安全计数场景使用可信客户端 IP，防止伪造代理头
        String clientIp = IpUtil.getTrustedClientIp(httpRequest);

        // 1. 黑名单检查（过期自动放行）
        LitemallIpBlacklist ipBlacklist = IpBlacklistManager.get(clientIp);
        if (ipBlacklist != null
                && Objects.equals(ipBlacklist.getStatus(), LitemallIpBlacklistService.STATUS_BANNED)) {
            LocalDateTime expireTime = ipBlacklist.getExpireTime();
            if (expireTime == null || expireTime.isAfter(LocalDateTime.now())) {
                httpResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
                httpResponse.setContentType("application/json;charset=UTF-8");
                httpResponse.getWriter().write("{\"errno\":403,\"errmsg\":\"访问被拒绝\",\"data\":null}");
                return;
            }
            // 已过期：移出内存缓存，放行
            IpBlacklistManager.rm(clientIp);
        }

        // 2. 注入特征检测
        String matched = findInjection(httpRequest);
        if (matched != null) {
            String requestUrl = truncate(httpRequest.getRequestURI(), 512);
            String requestParams = truncate(getRequestParams(httpRequest), 512);
            logger.warn("检测到SQL注入攻击，来自IP: " + clientIp + ", URL: " + requestUrl + ", params: " + requestParams);

            // 自动将IP加入黑名单，记录URL和参数
            LitemallIpBlacklist record = litemallIpBlacklistService.addToBlacklist(
                    clientIp, "SQL注入攻击", null, requestUrl, requestParams);
            if (record != null) {
                IpBlacklistManager.add(clientIp, record);
            }

            httpResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
            httpResponse.setContentType("application/json;charset=UTF-8");
            httpResponse.getWriter().write("{\"errno\":403,\"errmsg\":\"检测到恶意请求，已被禁止访问\",\"data\":null}");
            return;
        }

        chain.doFilter(request, response);
    }

    /**
     * 检测请求中的注入特征。
     * @return 命中高置信特征时返回特征描述；仅命中中置信特征时记录日志并返回 null；无命中返回 null
     */
    private String findInjection(HttpServletRequest request) {
        // 检查 Query String（URL 解码后检测，覆盖编码绕过）
        String queryString = request.getQueryString();
        if (queryString != null && !queryString.isEmpty()) {
            String decoded = queryString;
            try {
                decoded = URLDecoder.decode(queryString, "UTF-8");
            } catch (Exception ignore) {
                // 解码失败按原值检测
            }
            String high = matchHigh(decoded);
            if (high != null) {
                return high;
            }
            matchMedium(decoded, request.getRequestURI());
        }

        // 检查表单参数（JSON 请求体不在本过滤器检测范围）
        Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames.hasMoreElements()) {
            String paramName = paramNames.nextElement();

            // 跳过非可疑参数以减少误判
            boolean isSuspicious = false;
            for (String suspicious : SUSPICIOUS_PARAMS) {
                if (paramName.toLowerCase().contains(suspicious)) {
                    isSuspicious = true;
                    break;
                }
            }
            if (!isSuspicious) {
                continue;
            }

            String[] values = request.getParameterValues(paramName);
            if (values == null) {
                continue;
            }
            for (String value : values) {
                if (value == null) {
                    continue;
                }
                String high = matchHigh(value);
                if (high != null) {
                    return high;
                }
                matchMedium(value, request.getRequestURI());
            }
        }

        return null;
    }

    private String matchHigh(String str) {
        for (Pattern pattern : HIGH_CONFIDENCE_PATTERNS) {
            if (pattern.matcher(str).find()) {
                return pattern.pattern();
            }
        }
        return null;
    }

    private void matchMedium(String str, String uri) {
        for (Pattern pattern : MEDIUM_CONFIDENCE_PATTERNS) {
            if (pattern.matcher(str).find()) {
                logger.warn("疑似SQL注入特征（仅告警不封禁），URL: " + uri + ", 特征: " + pattern.pattern());
                return;
            }
        }
    }

    /**
     * 获取请求参数摘要（用于封禁记录取证）
     */
    private String getRequestParams(HttpServletRequest request) {
        StringBuilder params = new StringBuilder();
        String queryString = request.getQueryString();
        if (queryString != null && !queryString.isEmpty()) {
            params.append("GET:?").append(queryString);
        }

        Enumeration<String> paramNames = request.getParameterNames();
        boolean hasPostParams = false;
        while (paramNames.hasMoreElements()) {
            if (!hasPostParams) {
                if (params.length() > 0) {
                    params.append(" | ");
                }
                params.append("POST:");
                hasPostParams = true;
            } else {
                params.append("&");
            }
            String paramName = paramNames.nextElement();
            // 取证记录同样不落密码明文
            if ("password".equalsIgnoreCase(paramName)) {
                params.append(paramName).append("=***");
                continue;
            }
            String[] values = request.getParameterValues(paramName);
            if (values == null) {
                continue;
            }
            for (String value : values) {
                params.append(paramName).append("=").append(value);
            }
        }

        return params.toString();
    }

    private String truncate(String str, int maxLength) {
        if (str == null) {
            return null;
        }
        if (str.length() <= maxLength) {
            return str;
        }
        return str.substring(0, maxLength);
    }

    @Override
    public void destroy() {
        logger.info("SQL注入检测过滤器销毁");
    }
}