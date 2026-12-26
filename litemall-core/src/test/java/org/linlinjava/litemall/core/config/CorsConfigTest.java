package org.linlinjava.litemall.core.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CORS 白名单配置单元测试：
 * 默认拒绝、精确匹配、通配符兜底移除、开发模式原型匹配与凭据开关。
 */
public class CorsConfigTest {

    private static CorsConfiguration build(String origins, String patterns, boolean credentials) {
        CorsConfig config = new CorsConfig();
        ReflectionTestUtils.setField(config, "allowedOrigins", origins);
        ReflectionTestUtils.setField(config, "allowedOriginPatterns", patterns);
        ReflectionTestUtils.setField(config, "allowCredentials", credentials);
        return ReflectionTestUtils.invokeMethod(config, "buildConfig");
    }

    @Test
    public void emptyWhitelistRejectsEverything() {
        CorsConfiguration c = build("", "", false);
        assertNull(c.checkOrigin("https://evil.example"));
        assertNull(c.checkOrigin("http://localhost:8080"));
        assertFalse(c.getAllowCredentials());
    }

    @Test
    public void exactOriginsAreAllowedAndOthersRejected() {
        CorsConfiguration c = build("https://a.example, https://b.example", "", false);
        assertEquals("https://a.example", c.checkOrigin("https://a.example"));
        assertEquals("https://b.example", c.checkOrigin("https://b.example"));
        assertNull(c.checkOrigin("https://evil.example"));
        // 精确匹配不做前缀/子串放行
        assertNull(c.checkOrigin("https://a.example.evil.example"));
    }

    @Test
    public void wildcardOriginIsAlwaysRemoved() {
        CorsConfiguration c = build("*", "", true);
        assertNull(c.checkOrigin("https://evil.example"), "通配符必须被移除，不能反射任意 Origin");
    }

    @Test
    public void wildcardMixedWithExplicitOrigins() {
        CorsConfiguration c = build("*, https://ok.example", "", false);
        assertEquals("https://ok.example", c.checkOrigin("https://ok.example"));
        assertNull(c.checkOrigin("https://evil.example"));
    }

    @Test
    public void devPatternMatchesLocalhostOnly() {
        CorsConfiguration c = build("", "http://localhost:*", false);
        // 回显具体 Origin 而非 *，保证与凭据兼容
        assertEquals("http://localhost:8080", c.checkOrigin("http://localhost:8080"));
        assertNull(c.checkOrigin("https://localhost:8080"), "协议必须字面匹配");
        assertNull(c.checkOrigin("http://localhost.evil.example"), "不能被子串欺骗");
    }

    @Test
    public void patternMetacharactersAreLiteral() {
        CorsConfiguration c = build("", "http://a.b.example", false);
        assertEquals("http://a.b.example", c.checkOrigin("http://a.b.example"));
        assertNull(c.checkOrigin("http://axbxexample"), "点号必须按字面量处理");
    }

    @Test
    public void credentialsFlagIsHonored() {
        assertTrue(build("https://a.example", "", true).getAllowCredentials());
        assertFalse(build("https://a.example", "", false).getAllowCredentials());
    }

    @Test
    public void nullOriginIsRejected() {
        CorsConfiguration c = build("https://a.example", "http://localhost:*", false);
        assertNull(c.checkOrigin(null));
        assertNull(c.checkOrigin(""));
    }
}