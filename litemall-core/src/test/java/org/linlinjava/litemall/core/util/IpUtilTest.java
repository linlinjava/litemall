package org.linlinjava.litemall.core.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 可信客户端 IP 解析单元测试：
 * 直连不可信时忽略代理头、可信代理时从 X-Forwarded-For 最右回溯、CIDR 匹配与单跳清洗。
 */
public class IpUtilTest {

    @BeforeEach
    public void setUp() {
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1", "10.0.0.0/24"));
    }

    @AfterEach
    public void tearDown() {
        // 恢复默认回环信任，避免污染其他测试
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
    }

    private static MockHttpServletRequest request(String remoteAddr, String xff) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        if (xff != null) {
            request.addHeader("x-forwarded-for", xff);
        }
        return request;
    }

    @Test
    public void untrustedDirectConnectionIgnoresProxyHeaders() {
        // 直连公网部署：攻击者自带 XFF 也不能改变用于限流的 IP
        assertEquals("203.0.113.7",
                IpUtil.getTrustedClientIp(request("203.0.113.7", "1.2.3.4")));
    }

    @Test
    public void trustedProxyTakesRightmostUntrustedHop() {
        // 最左 6.6.6.6 为客户端伪造值，最右不可信跳才是代理所见真实客户端
        assertEquals("203.0.113.9",
                IpUtil.getTrustedClientIp(request("127.0.0.1", "6.6.6.6, 203.0.113.9")));
    }

    @Test
    public void multiLevelTrustedProxiesAreSkipped() {
        assertEquals("203.0.113.9",
                IpUtil.getTrustedClientIp(request("127.0.0.1", "6.6.6.6, 203.0.113.9, 10.0.0.5")));
    }

    @Test
    public void allTrustedChainFallsBackToLeftmost() {
        assertEquals("10.0.0.5",
                IpUtil.getTrustedClientIp(request("127.0.0.1", "10.0.0.5, 10.0.0.6")));
    }

    @Test
    public void noXffReturnsDirectAddress() {
        assertEquals("127.0.0.1", IpUtil.getTrustedClientIp(request("127.0.0.1", null)));
        assertEquals("127.0.0.1", IpUtil.getTrustedClientIp(request("127.0.0.1", "  ")));
    }

    @Test
    public void unknownHopsAreSkipped() {
        assertEquals("203.0.113.9",
                IpUtil.getTrustedClientIp(request("127.0.0.1", "203.0.113.9, unknown")));
    }

    @Test
    public void ipv4PortSuffixIsStripped() {
        assertEquals("203.0.113.9",
                IpUtil.getTrustedClientIp(request("127.0.0.1", "203.0.113.9:12345")));
    }

    @Test
    public void ipv6BracketsAreStripped() {
        assertEquals("2001:db8::1",
                IpUtil.getTrustedClientIp(request("127.0.0.1", "[2001:db8::1]")));
    }

    @Test
    public void nullRemoteAddrReturnsEmpty() {
        assertEquals("", IpUtil.getTrustedClientIp(request(null, "1.2.3.4")));
    }

    @Test
    public void cidrMatching() {
        assertTrue(IpUtil.isTrustedProxy("10.0.0.0"));
        assertTrue(IpUtil.isTrustedProxy("10.0.0.255"));
        assertFalse(IpUtil.isTrustedProxy("10.0.1.0"));
        assertTrue(IpUtil.isTrustedProxy("127.0.0.1"));
        assertFalse(IpUtil.isTrustedProxy("203.0.113.7"));
        assertFalse(IpUtil.isTrustedProxy(null));
        assertFalse(IpUtil.isTrustedProxy(""));
    }

    @Test
    public void cidrPrefixBoundaries() {
        IpUtil.setTrustedProxies(Collections.singletonList("192.168.1.7/32"));
        assertTrue(IpUtil.isTrustedProxy("192.168.1.7"));
        assertFalse(IpUtil.isTrustedProxy("192.168.1.8"));

        IpUtil.setTrustedProxies(Collections.singletonList("0.0.0.0/0"));
        assertTrue(IpUtil.isTrustedProxy("203.0.113.7"));
    }

    @Test
    public void invalidCidrRulesNeverMatch() {
        IpUtil.setTrustedProxies(Arrays.asList("10.0.0.0/33", "10.0.0.0/-1", "abc/24", "10.0.0.256/24", "10.0.0.0"));
        assertFalse(IpUtil.isTrustedProxy("10.0.0.1"));
        assertTrue(IpUtil.isTrustedProxy("10.0.0.0"), "精确规则仍然有效");
    }

    @Test
    public void emptyTrustedListMeansDirectDeploy() {
        IpUtil.setTrustedProxies(null);
        assertFalse(IpUtil.isTrustedProxy("127.0.0.1"));
        assertEquals("127.0.0.1", IpUtil.getTrustedClientIp(request("127.0.0.1", "1.2.3.4")));
    }

    @Test
    public void legacyGetIpAddrTakesRightmostHop() {
        assertEquals("2.2.2.2", IpUtil.getIpAddr(request("203.0.113.7", "1.1.1.1, 2.2.2.2")));
    }
}