package org.linlinjava.litemall.admin.shiro;

import org.apache.shiro.authz.AuthorizationException;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallAdmin;
import org.linlinjava.litemall.db.service.LitemallAdminService;
import org.linlinjava.litemall.db.service.LitemallPermissionService;
import org.linlinjava.litemall.db.service.LitemallRoleService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CWE-863 回归测试：鉴权必须基于数据库中管理员的当前状态与角色，
 * 而非登录时写入会话的旧主体，使删除管理员、撤销角色立即生效。
 */
public class AdminAuthorizingRealmTest {

    private static class StubAdminService extends LitemallAdminService {
        LitemallAdmin current;

        @Override
        public LitemallAdmin findAdmin(Integer id) {
            return current;
        }
    }

    private static class StubRoleService extends LitemallRoleService {
        Integer[] queriedRoleIds;

        @Override
        public Set<String> queryByIds(Integer[] roleIds) {
            this.queriedRoleIds = roleIds;
            return Collections.singleton("运营角色");
        }
    }

    private static class StubPermissionService extends LitemallPermissionService {
        Integer[] queriedRoleIds;

        @Override
        public Set<String> queryByRoleIds(Integer[] roleIds) {
            this.queriedRoleIds = roleIds;
            return Collections.singleton("admin:goods:list");
        }
    }

    private AdminAuthorizingRealm realm;
    private StubAdminService adminService;
    private StubRoleService roleService;
    private StubPermissionService permissionService;
    private SimplePrincipalCollection loggedInPrincipals;

    @BeforeEach
    public void setUp() {
        realm = new AdminAuthorizingRealm();
        adminService = new StubAdminService();
        roleService = new StubRoleService();
        permissionService = new StubPermissionService();
        ReflectionTestUtils.setField(realm, "adminService", adminService);
        ReflectionTestUtils.setField(realm, "roleService", roleService);
        ReflectionTestUtils.setField(realm, "permissionService", permissionService);

        // 模拟登录时保存在会话中的管理员主体（仍持有旧角色）
        LitemallAdmin stale = new LitemallAdmin();
        stale.setId(1);
        stale.setUsername("admin");
        stale.setRoleIds(new Integer[]{1});
        loggedInPrincipals = new SimplePrincipalCollection(stale, "adminRealm");
    }

    @Test
    public void usesCurrentRoleIdsFromDatabase() {
        LitemallAdmin current = new LitemallAdmin();
        current.setId(1);
        current.setUsername("admin");
        current.setRoleIds(new Integer[]{2});
        current.setDeleted(false);
        adminService.current = current;

        AuthorizationInfo info = realm.doGetAuthorizationInfo(loggedInPrincipals);

        assertEquals(Collections.singleton("运营角色"), info.getRoles());
        assertEquals(Collections.singleton("admin:goods:list"), info.getStringPermissions());
        assertArrayEquals(new Integer[]{2}, roleService.queriedRoleIds);
        assertArrayEquals(new Integer[]{2}, permissionService.queriedRoleIds);
    }

    @Test
    public void rejectsDeletedAdmin() {
        LitemallAdmin deleted = new LitemallAdmin();
        deleted.setId(1);
        deleted.setUsername("admin");
        deleted.setRoleIds(new Integer[]{1});
        deleted.setDeleted(true);
        adminService.current = deleted;

        assertThrows(AuthorizationException.class,
                () -> realm.doGetAuthorizationInfo(loggedInPrincipals));
    }

    @Test
    public void returnsEmptyAuthorizationWhenRolesRevoked() {
        LitemallAdmin current = new LitemallAdmin();
        current.setId(1);
        current.setUsername("admin");
        current.setRoleIds(new Integer[0]);
        current.setDeleted(false);
        adminService.current = current;

        AuthorizationInfo info = realm.doGetAuthorizationInfo(loggedInPrincipals);

        assertTrue(info.getRoles().isEmpty());
        assertTrue(info.getStringPermissions().isEmpty());
    }
}
