package org.linlinjava.litemall.admin.shiro;


import org.apache.shiro.authc.*;
import org.apache.shiro.authz.AuthorizationException;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.authz.SimpleAuthorizationInfo;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.subject.support.DefaultSubjectContext;
import org.apache.shiro.util.ThreadContext;
import org.linlinjava.litemall.core.util.bcrypt.BCryptPasswordEncoder;
import org.linlinjava.litemall.db.domain.LitemallAdmin;
import org.linlinjava.litemall.db.service.LitemallAdminService;
import org.linlinjava.litemall.db.service.LitemallPermissionService;
import org.linlinjava.litemall.db.service.LitemallRoleService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 下面三个Autowired注解需要配合Lazy注解使用，否则会导致这三个service相关的事务失效。
 * https://gitee.com/linlinjava/litemall/issues/I3I94X#note_4809495
 */
public class AdminAuthorizingRealm extends AuthorizingRealm {

    @Autowired
    @Lazy
    private LitemallAdminService adminService;
    @Autowired
    @Lazy
    private LitemallRoleService roleService;
    @Autowired
    @Lazy
    private LitemallPermissionService permissionService;

    @Override
    protected AuthorizationInfo doGetAuthorizationInfo(PrincipalCollection principals) {
        if (principals == null) {
            throw new AuthorizationException("PrincipalCollection method argument cannot be null.");
        }

        LitemallAdmin sessionAdmin = (LitemallAdmin) getAvailablePrincipal(principals);
        if (sessionAdmin == null || sessionAdmin.getId() == null) {
            throw new AuthorizationException("管理员身份信息无效");
        }

        // 不使用登录时写入会话的管理员及 roleIds：每次鉴权从数据库重新加载当前账号，
        // 使管理员删除、角色撤销和权限回收对已登录会话立即生效（CWE-863）。
        LitemallAdmin admin = adminService.findAdmin(sessionAdmin.getId());
        Session session = currentSessionOrNull();
        if (admin == null || Boolean.TRUE.equals(admin.getDeleted())) {
            stopSession(session);
            throw new AuthorizationException("管理员账号不存在或已删除");
        }
        refreshSessionPrincipal(session, admin);

        Integer[] roleIds = admin.getRoleIds();
        SimpleAuthorizationInfo info = new SimpleAuthorizationInfo();
        // Shiro 的 SimpleAuthorizationInfo 默认不初始化集合，撤销全部角色时需显式返回空集合
        info.setRoles(new HashSet<>());
        info.setStringPermissions(new HashSet<>());
        if (roleIds == null || roleIds.length == 0) {
            return info;
        }
        Set<String> roles = roleService.queryByIds(roleIds);
        Set<String> permissions = permissionService.queryByRoleIds(roleIds);
        info.setRoles(roles);
        info.setStringPermissions(permissions);
        return info;
    }

    private Session currentSessionOrNull() {
        Subject subject = ThreadContext.getSubject();
        return subject == null ? null : subject.getSession(false);
    }

    private void stopSession(Session session) {
        if (session != null) {
            try {
                session.stop();
            } catch (Exception ignored) {
                // 会话可能已过期，鉴权仍会因账号不存在或已删除而拒绝
            }
        }
    }

    /**
     * 同步更新会话中保存的主体，使直接读取 SecurityUtils.getSubject().getPrincipal()
     * 的业务代码（如超管判断）也能看到最新的角色和用户名。
     */
    private void refreshSessionPrincipal(Session session, LitemallAdmin admin) {
        if (session == null) {
            return;
        }
        Object attribute = session.getAttribute(DefaultSubjectContext.PRINCIPALS_SESSION_KEY);
        if (!(attribute instanceof PrincipalCollection)) {
            return;
        }
        Object primary = ((PrincipalCollection) attribute).getPrimaryPrincipal();
        if (!(primary instanceof LitemallAdmin)) {
            return;
        }
        LitemallAdmin stored = (LitemallAdmin) primary;
        if (!Objects.equals(stored.getId(), admin.getId())) {
            return;
        }
        if (!Arrays.equals(stored.getRoleIds(), admin.getRoleIds())
                || !Objects.equals(stored.getUsername(), admin.getUsername())) {
            session.setAttribute(DefaultSubjectContext.PRINCIPALS_SESSION_KEY,
                    new SimplePrincipalCollection(admin, getName()));
        }
    }

    @Override
    protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) throws AuthenticationException {

        UsernamePasswordToken upToken = (UsernamePasswordToken) token;
        String username = upToken.getUsername();
        String password = new String(upToken.getPassword());

        if (StringUtils.isEmpty(username)) {
            throw new AccountException("用户名不能为空");
        }
        if (StringUtils.isEmpty(password)) {
            throw new AccountException("密码不能为空");
        }

        List<LitemallAdmin> adminList = adminService.findAdmin(username);
        Assert.state(adminList.size() < 2, "同一个用户名存在两个账户");
        if (adminList.size() == 0) {
            throw new UnknownAccountException("找不到用户（" + username + "）的帐号信息");
        }
        LitemallAdmin admin = adminList.get(0);

        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        if (!encoder.matches(password, admin.getPassword())) {
            throw new UnknownAccountException("找不到用户（" + username + "）的帐号信息");
        }

        return new SimpleAuthenticationInfo(admin, password, getName());
    }

}
