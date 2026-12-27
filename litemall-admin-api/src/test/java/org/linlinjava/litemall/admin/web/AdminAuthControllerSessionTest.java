package org.linlinjava.litemall.admin.web;

import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.SimpleAuthenticationInfo;
import org.apache.shiro.authc.UnknownAccountException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.authz.SimpleAuthorizationInfo;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.session.InvalidSessionException;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.apache.shiro.web.subject.WebSubject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.admin.shiro.AdminWebSessionManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.Serializable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 登录会话轮换（防会话固定）契约：
 * Shiro 默认沿用登录前已存在的会话ID——若该ID由攻击者预设（如经 Cookie 通道），
 * 登录成功后攻击者即持有已认证会话。migrateSession 必须把认证状态迁移到
 * 全新会话、停用旧会话，并同步更新会话 Cookie。
 *
 * 使用真实 Shiro 安全管理体系 + 内存会话 + Stub Realm 验证，不依赖数据库。
 */
public class AdminAuthControllerSessionTest {

    private static class StubRealm extends AuthorizingRealm {
        @Override
        protected AuthorizationInfo doGetAuthorizationInfo(PrincipalCollection principals) {
            return new SimpleAuthorizationInfo();
        }

        @Override
        protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
            if (!"admin123".equals(token.getPrincipal())) {
                throw new UnknownAccountException();
            }
            return new SimpleAuthenticationInfo("admin123", "password123", getName());
        }
    }

    private DefaultWebSecurityManager securityManager;

    @BeforeEach
    public void setUp() {
        securityManager = new DefaultWebSecurityManager();
        securityManager.setRealm(new StubRealm());
        AdminWebSessionManager sessionManager = new AdminWebSessionManager();
        // 测试环境不启动会话校验调度线程
        sessionManager.setSessionValidationSchedulerEnabled(false);
        securityManager.setSessionManager(sessionManager);
        ThreadContext.bind(securityManager);
    }

    @AfterEach
    public void tearDown() {
        ThreadContext.remove();
    }

    private Subject newSubject(MockHttpServletRequest request, MockHttpServletResponse response) {
        return new WebSubject.Builder(securityManager, request, response).buildSubject();
    }

    /**
     * 模拟会话固定前置：登录前已存在会话，登录后 Shiro 沿用其ID。
     * 返回执行登录的 Subject（与生产一致：控制器持有的是同一个会话已绑定的 Subject）。
     */
    private Subject loginWithPreexistingSession(MockHttpServletRequest request, MockHttpServletResponse response) {
        Subject subject = newSubject(request, response);
        Session preLogin = subject.getSession(true);
        subject.login(new UsernamePasswordToken("admin123", "password123"));
        assertEquals(preLogin.getId(), subject.getSession().getId(),
                "前提确认：Shiro 默认沿用登录前会话ID（会话固定风险来源）");
        return subject;
    }

    @Test
    public void rotationIssuesNewIdAndStopsOldSession() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Subject subject = loginWithPreexistingSession(request, response);
        Session oldSession = subject.getSession();
        Serializable oldId = oldSession.getId();

        Serializable newId = AdminAuthController.migrateSession(subject, request, response);

        assertNotEquals(oldId, newId, "轮换后必须签发全新会话ID");
        // 旧会话已停用：任何属性访问都应抛会话失效异常
        assertThrows(InvalidSessionException.class, () -> oldSession.getAttribute("probe"),
                "旧会话必须被停用");
    }

    @Test
    public void migratedSessionKeepsAuthenticationAndAttributes() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Subject subject = loginWithPreexistingSession(request, response);
        subject.getSession().setAttribute("biz-key", "biz-value");

        Serializable newId = AdminAuthController.migrateSession(subject, request, response);

        // 后续请求携带新令牌：认证状态与业务属性完整迁移
        MockHttpServletRequest nextRequest = new MockHttpServletRequest("GET", "/admin/auth/info");
        nextRequest.addHeader(AdminWebSessionManager.LOGIN_TOKEN_KEY, newId.toString());
        Subject nextSubject = newSubject(nextRequest, new MockHttpServletResponse());
        assertTrue(nextSubject.isAuthenticated(), "新会话应保持已认证状态");
        assertEquals("admin123", nextSubject.getPrincipal());
        assertEquals("biz-value", nextSubject.getSession().getAttribute("biz-key"));
    }

    @Test
    public void oldSessionIdNoLongerAuthenticates() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Subject subject = loginWithPreexistingSession(request, response);
        Serializable oldId = subject.getSession().getId();

        AdminAuthController.migrateSession(subject, request, response);

        // 攻击者持有的旧会话ID不再对应任何已认证会话
        MockHttpServletRequest attackRequest = new MockHttpServletRequest("GET", "/admin/auth/info");
        attackRequest.addHeader(AdminWebSessionManager.LOGIN_TOKEN_KEY, oldId.toString());
        Subject attackSubject = newSubject(attackRequest, new MockHttpServletResponse());
        assertFalse(attackSubject.isAuthenticated(), "旧会话ID不得再认证通过");
    }

    @Test
    public void sessionCookieUpdatedToNewId() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Subject subject = loginWithPreexistingSession(request, response);

        Serializable newId = AdminAuthController.migrateSession(subject, request, response);

        boolean cookieUpdated = response.getHeaders("Set-Cookie").stream()
                .anyMatch(v -> v.contains(newId.toString()));
        assertTrue(cookieUpdated, "会话 Cookie 应同步更新为新会话ID");
    }
}