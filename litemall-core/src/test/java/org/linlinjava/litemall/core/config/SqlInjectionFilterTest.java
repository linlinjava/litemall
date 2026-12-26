package org.linlinjava.litemall.core.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.cache.IpBlacklistManager;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.core.util.IpUtil;
import org.linlinjava.litemall.db.domain.LitemallIpBlacklist;
import org.linlinjava.litemall.db.service.LitemallIpBlacklistService;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SQL 注入检测过滤器单元测试：
 * 开关与预检放行、高置信封禁、中置信仅告警、编码绕过覆盖、密码参数豁免、
 * 黑名单过期放行与可信 IP 取用（防 XFF 伪造嫁祸）。
 * 黑名单服务以手写替身注入（不依赖字节码生成库，兼容任意构建 JDK）。
 */
public class SqlInjectionFilterTest {

    /** 记录封禁调用的黑名单服务替身 */
    private static class RecordingBlacklistService extends LitemallIpBlacklistService {
        LitemallIpBlacklist toReturn;
        final List<String> bannedIps = new ArrayList<>();

        @Override
        public LitemallIpBlacklist addToBlacklist(String ip, String reason, Integer expireMinutes,
                                                  String url, String params) {
            bannedIps.add(ip);
            return toReturn;
        }
    }

    private SqlInjectionFilter filter;
    private RecordingBlacklistService blacklistService;

    @BeforeEach
    public void setUp() {
        filter = new SqlInjectionFilter();
        blacklistService = new RecordingBlacklistService();
        ReflectionTestUtils.setField(filter, "litemallIpBlacklistService", blacklistService);
        SystemConfig.updateConfigs(Collections.singletonMap(SystemConfig.LITEMALL_MALL_IPBLACKLIST, "true"));
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
    }

    @AfterEach
    public void tearDown() {
        SystemConfig.updateConfigs(Collections.singletonMap(SystemConfig.LITEMALL_MALL_IPBLACKLIST, "false"));
        IpUtil.setTrustedProxies(Arrays.asList("127.0.0.1", "::1"));
        for (String ip : new String[]{"203.0.113.50", "203.0.113.51", "203.0.113.52", "203.0.113.53", "9.9.9.9"}) {
            IpBlacklistManager.rm(ip);
        }
    }

    private static MockHttpServletRequest get(String remoteAddr, String queryString) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/admin/goods/list");
        request.setRemoteAddr(remoteAddr);
        request.setQueryString(queryString);
        return request;
    }

    private static LitemallIpBlacklist bannedRecord(LocalDateTime expireTime) {
        LitemallIpBlacklist record = new LitemallIpBlacklist();
        record.setStatus(LitemallIpBlacklistService.STATUS_BANNED);
        record.setExpireTime(expireTime);
        return record;
    }

    @Test
    public void switchOffPassesEverything() throws Exception {
        SystemConfig.updateConfigs(Collections.singletonMap(SystemConfig.LITEMALL_MALL_IPBLACKLIST, "false"));
        MockHttpServletRequest request = get("203.0.113.50", "id=1 union select 1,2");
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "开关关闭时应直接放行");
    }

    @Test
    public void optionsPreflightIsAlwaysAllowed() throws Exception {
        MockHttpServletRequest request = get("203.0.113.50", "id=1 union select 1,2");
        request.setMethod("OPTIONS");
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "CORS 预检应放行");
    }

    @Test
    public void highConfidenceInjectionBansIp() throws Exception {
        blacklistService.toReturn = bannedRecord(null);

        MockHttpServletRequest request = get("203.0.113.50", "id=1 union select 1,2");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);

        assertEquals(403, response.getStatus());
        assertNull(chain.getRequest(), "命中高置信特征不应放行");
        assertEquals(Collections.singletonList("203.0.113.50"), blacklistService.bannedIps);
        assertTrue(IpBlacklistManager.contains("203.0.113.50"), "封禁应同步到内存缓存");
    }

    @Test
    public void urlEncodedInjectionIsDetected() throws Exception {
        blacklistService.toReturn = bannedRecord(null);
        MockHttpServletRequest request = get("203.0.113.51", "id=1%20union%20select%201");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertEquals(403, response.getStatus(), "URL 编码绕过应被解码后检出");
    }

    @Test
    public void tautologyAndTimeBlindInjectionAreDetected() throws Exception {
        blacklistService.toReturn = bannedRecord(null);
        for (String payload : new String[]{"keyword=x' or 1=1--", "id=sleep(5)", "id=1;drop table users"}) {
            MockHttpServletRequest request = get("203.0.113.52", payload);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertEquals(403, response.getStatus(), "应拦截: " + payload);
            IpBlacklistManager.rm("203.0.113.52");
        }
    }

    @Test
    public void mediumConfidenceOnlyWarnsAndPasses() throws Exception {
        MockHttpServletRequest request = get("203.0.113.50", "keyword=hello--world");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertNotNull(chain.getRequest(), "中置信特征仅告警不封禁");
        assertEquals(200, response.getStatus());
        assertTrue(blacklistService.bannedIps.isEmpty(), "中置信特征不应封禁");
    }

    @Test
    public void passwordParameterIsExempt() throws Exception {
        MockHttpServletRequest request = get("203.0.113.50", null);
        request.setParameter("password", "1 union select 1,2");
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "密码内容任意，不应触发封禁");
    }

    @Test
    public void nonSuspiciousParameterIsSkipped() throws Exception {
        MockHttpServletRequest request = get("203.0.113.50", null);
        request.setParameter("remark", "1 union select 1,2");
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "非可疑参数不参与检测");
    }

    @Test
    public void suspiciousFormParameterIsDetected() throws Exception {
        blacklistService.toReturn = bannedRecord(null);
        MockHttpServletRequest request = get("203.0.113.50", null);
        request.setParameter("username", "admin' or 1=1--");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertEquals(403, response.getStatus());
    }

    @Test
    public void blacklistedIpIsRejectedWithoutDetection() throws Exception {
        IpBlacklistManager.add("203.0.113.53", bannedRecord(LocalDateTime.now().plusHours(1)));
        MockHttpServletRequest request = get("203.0.113.53", null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertEquals(403, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    public void expiredBlacklistEntryIsRemovedAndPassed() throws Exception {
        IpBlacklistManager.add("203.0.113.53", bannedRecord(LocalDateTime.now().minusMinutes(1)));
        MockHttpServletRequest request = get("203.0.113.53", null);
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "过期封禁应放行");
        assertFalse(IpBlacklistManager.contains("203.0.113.53"), "过期记录应移出缓存");
    }

    @Test
    public void banUsesTrustedClientIpNotSpoofedHeader() throws Exception {
        blacklistService.toReturn = bannedRecord(null);
        // 直连来自可信回环代理，XFF 最右不可信跳才是真实客户端
        MockHttpServletRequest request = get("127.0.0.1", "id=1 union select 1,2");
        request.addHeader("x-forwarded-for", "9.9.9.9");
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        assertEquals(Collections.singletonList("9.9.9.9"), blacklistService.bannedIps);
        assertTrue(IpBlacklistManager.contains("9.9.9.9"));
        assertFalse(IpBlacklistManager.contains("127.0.0.1"), "不能把代理自身封禁");
    }
}