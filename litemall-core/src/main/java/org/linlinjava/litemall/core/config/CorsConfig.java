package org.linlinjava.litemall.core.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * CORS 安全配置（白名单模式）。
 *
 * 历史问题：原实现反射任意 Origin 且允许携带凭据，任意恶意网站可携带受害者
 * Cookie 发起跨域请求并读取响应，属于高危配置错误。
 *
 * 现约定：
 * - 仅允许在 litemall.cors.allowed-origins 中显式配置的来源（精确匹配，不反射）；
 * - allowed-origin-patterns 仅供开发环境本地调试（如 http://localhost:*），生产禁用通配；
 * - 未配置任何来源时，不输出任何 CORS 头（同源访问不受影响）；
 * - 通配符 "*" 永远不允许与凭据同时启用；
 * - 携带凭据（Cookie）默认关闭：管理 API 通过自定义请求头 X-Litemall-Admin-Token
 *   认证，跨域请求无需 Cookie；如确有需要可通过 litemall.cors.allow-credentials 开启。
 *
 * 注：本项目基于 Spring Boot 2.1.x（Spring 5.1），CorsConfiguration 尚无
 * setAllowedOriginPatterns 方法，这里通过覆写 checkOrigin 实现等价的原型匹配。
 */
@Configuration
public class CorsConfig {

    private static final Logger logger = LoggerFactory.getLogger(CorsConfig.class);

    // 当前跨域请求最大有效时长。这里默认30天
    private long maxAge = 30 * 24 * 60 * 60;

    /**
     * 允许跨域的来源白名单（精确 Origin，逗号分隔）。
     * 默认为空，即默认拒绝所有跨域请求。
     */
    @Value("${litemall.cors.allowed-origins:}")
    private String allowedOrigins;

    /**
     * 允许跨域的来源模式（开发环境本地调试用，逗号分隔，支持 * 通配）。
     * 生产环境必须保持为空。
     */
    @Value("${litemall.cors.allowed-origin-patterns:}")
    private String allowedOriginPatterns;

    /**
     * 是否允许跨域请求携带凭据（Cookie），默认关闭。
     * 管理 API 使用自定义请求头 X-Litemall-Admin-Token 认证，跨域请求无需 Cookie；
     * 仅当确有基于 Cookie 的跨域认证需求时才显式配置为 true。
     */
    @Value("${litemall.cors.allow-credentials:false}")
    private boolean allowCredentials;

    private CorsConfiguration buildConfig() {
        List<String> origins = splitToList(allowedOrigins);
        List<String> patterns = splitToList(allowedOriginPatterns);

        // 安全兜底：通配符来源一律拒绝，避免退化为反射任意 Origin
        origins.remove(CorsConfiguration.ALL);
        patterns.remove(CorsConfiguration.ALL);

        PatternCorsConfiguration corsConfiguration = new PatternCorsConfiguration(patterns);
        corsConfiguration.setMaxAge(maxAge);

        if (origins.isEmpty() && patterns.isEmpty()) {
            // 未配置白名单时不注册任何允许来源，CorsFilter 对跨域请求不输出 CORS 头
            logger.warn("CORS 白名单为空，已拒绝所有跨域请求；如需放行请在配置中设置 litemall.cors.allowed-origins");
            corsConfiguration.setAllowCredentials(false);
            return corsConfiguration;
        }

        if (!origins.isEmpty()) {
            corsConfiguration.setAllowedOrigins(origins);
            logger.info("CORS 允许来源（精确匹配）: {}", String.join(", ", origins));
        }
        if (!patterns.isEmpty()) {
            logger.info("CORS 允许来源模式（仅限开发环境）: {}", String.join(", ", patterns));
        }

        // 凭据开关可配置（默认关闭）：管理 API 使用自定义 Token 头认证，无需 Cookie；
        // 通配符来源已被上方移除，开启凭据时也不会退化为反射任意 Origin
        corsConfiguration.setAllowCredentials(allowCredentials);
        if (allowCredentials) {
            logger.info("CORS 已开启凭据携带（Allow-Credentials），请确认白名单来源可信");
        }
        corsConfiguration.addAllowedHeader(CorsConfiguration.ALL);
        corsConfiguration.addAllowedMethod(CorsConfiguration.ALL);
        return corsConfiguration;
    }

    private List<String> splitToList(String value) {
        List<String> result = new ArrayList<>();
        if (StringUtils.hasText(value)) {
            for (String item : value.split(",")) {
                String trimmed = item.trim();
                if (StringUtils.hasText(trimmed)) {
                    result.add(trimmed);
                }
            }
        }
        return result;
    }

    // 注意：不能直接返回 CorsFilter Bean。
    // 参考 https://blog.csdn.net/saygood999/article/details/119205072
    // 直接注册时 Shiro 过滤器优先级可能高于 CORS，导致跨域预检失败；
    // 这里用 FilterRegistrationBean 显式设置 order=0，保证 CORS 最先执行。
    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration() {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", buildConfig());
        FilterRegistrationBean<CorsFilter> bean = new FilterRegistrationBean<>(new CorsFilter(source));
        bean.setOrder(0);
        return bean;
    }

    /**
     * 支持 Origin 通配模式的 CorsConfiguration（Spring 5.1 兼容实现）。
     * 精确白名单走父类逻辑；未命中时再按模式匹配（如 http://localhost:*）。
     */
    private static class PatternCorsConfiguration extends CorsConfiguration {

        private final List<String> originPatterns;

        PatternCorsConfiguration(List<String> originPatterns) {
            this.originPatterns = originPatterns;
        }

        @Override
        public String checkOrigin(String requestOrigin) {
            String exact = super.checkOrigin(requestOrigin);
            if (exact != null) {
                return exact;
            }
            if (!StringUtils.hasText(requestOrigin)) {
                return null;
            }
            for (String pattern : originPatterns) {
                if (matchOrigin(pattern, requestOrigin)) {
                    // 回显具体 Origin（而非 *），保证与 Allow-Credentials 兼容
                    return requestOrigin;
                }
            }
            return null;
        }

        private static boolean matchOrigin(String pattern, String origin) {
            // 将 "http://localhost:*" 之类的模式转正则：除 * 外全部按字面量处理
            StringBuilder regex = new StringBuilder();
            for (char c : pattern.toCharArray()) {
                if (c == '*') {
                    regex.append(".*");
                } else {
                    regex.append(Pattern.quote(String.valueOf(c)));
                }
            }
            return origin.matches(regex.toString());
        }
    }
}