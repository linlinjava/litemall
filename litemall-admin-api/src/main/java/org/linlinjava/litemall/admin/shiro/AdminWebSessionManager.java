package org.linlinjava.litemall.admin.shiro;

import com.alibaba.druid.util.StringUtils;
import org.apache.shiro.session.InvalidSessionException;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.support.DefaultSubjectContext;
import org.apache.shiro.web.servlet.Cookie;
import org.apache.shiro.web.servlet.ShiroHttpServletRequest;
import org.apache.shiro.web.servlet.SimpleCookie;
import org.apache.shiro.web.session.mgt.DefaultWebSessionManager;
import org.apache.shiro.web.util.WebUtils;
import org.linlinjava.litemall.db.domain.LitemallAdmin;

import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import java.io.Serializable;
import java.util.Collection;

public class AdminWebSessionManager extends DefaultWebSessionManager {

    public static final String LOGIN_TOKEN_KEY = "X-Litemall-Admin-Token";
    private static final String REFERENCED_SESSION_ID_SOURCE = "Stateless request";


    public AdminWebSessionManager() {
        this(MILLIS_PER_HOUR * 6, false);
    }

    /**
     * @param globalSessionTimeoutMillis 会话超时（毫秒）
     * @param cookieSecure               会话 Cookie 是否加 Secure 属性（仅 HTTPS 传输，生产 HTTPS 部署应为 true）
     */
    public AdminWebSessionManager(long globalSessionTimeoutMillis, boolean cookieSecure) {
        super();
        setGlobalSessionTimeout(globalSessionTimeoutMillis);
//        setSessionIdCookieEnabled(false);
        setSessionIdUrlRewritingEnabled(false);

        // 会话 Cookie 加固：HttpOnly 防脚本读取，SameSite=Lax 防跨站请求携带，Secure 按部署形态配置。
        // 前端主认证通道为 X-Litemall-Admin-Token 请求头，Cookie 仅为备用通道，加固不影响主流程。
        SimpleCookie cookie = new SimpleCookie("JSESSIONID");
        cookie.setHttpOnly(true);
        cookie.setSecure(cookieSecure);
        cookie.setSameSite(Cookie.SameSiteOptions.LAX);
        setSessionIdCookie(cookie);
    }

    @Override
    protected Serializable getSessionId(ServletRequest request, ServletResponse response) {
        String id = WebUtils.toHttp(request).getHeader(LOGIN_TOKEN_KEY);
        if (!StringUtils.isEmpty(id)) {
            request.setAttribute(ShiroHttpServletRequest.REFERENCED_SESSION_ID_SOURCE, REFERENCED_SESSION_ID_SOURCE);
            request.setAttribute(ShiroHttpServletRequest.REFERENCED_SESSION_ID, id);
            request.setAttribute(ShiroHttpServletRequest.REFERENCED_SESSION_ID_IS_VALID, Boolean.TRUE);
            // 参考 https://blog.csdn.net/narutots/article/details/120363843
            request.setAttribute(ShiroHttpServletRequest.SESSION_ID_URL_REWRITING_ENABLED, this.isSessionIdUrlRewritingEnabled());
            return id;
        } else {
            return super.getSessionId(request, response);
        }
    }

    /**
     * 停用指定管理员的全部活跃会话，供管理员删除时调用，
     * 防止旧令牌继续以登录时的身份访问系统（CWE-863）。
     */
    public void stopSessionsForAdmin(Integer adminId) {
        if (adminId == null) {
            return;
        }
        Collection<Session> activeSessions = getActiveSessions();
        if (activeSessions == null) {
            return;
        }
        for (Session session : activeSessions) {
            Object principals = session.getAttribute(DefaultSubjectContext.PRINCIPALS_SESSION_KEY);
            if (!(principals instanceof PrincipalCollection)) {
                continue;
            }
            Object primary = ((PrincipalCollection) principals).getPrimaryPrincipal();
            if (primary instanceof LitemallAdmin && adminId.equals(((LitemallAdmin) primary).getId())) {
                try {
                    session.stop();
                } catch (InvalidSessionException ignored) {
                    // 会话已失效，无需重复停用
                }
            }
        }
    }
}
