package org.linlinjava.litemall.admin.web;

import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.admin.service.LogHelper;
import org.linlinjava.litemall.db.domain.LitemallAdmin;
import org.linlinjava.litemall.db.domain.LitemallPermission;
import org.linlinjava.litemall.db.domain.LitemallRole;
import org.linlinjava.litemall.db.service.LitemallAdminService;
import org.linlinjava.litemall.db.service.LitemallPermissionService;
import org.linlinjava.litemall.db.service.LitemallRoleService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 角色与授权变更审计契约：角色增删改、授权分配属提权风险最高的操作，
 * 必须写入安全审计日志；对超级权限角色的变更尝试被拒绝时同样留痕。
 */
public class AdminRoleControllerTest {

    private static class StubRoleService extends LitemallRoleService {
        LitemallRole added;
        LitemallRole updated;
        Integer deletedId;

        @Override
        public boolean checkExist(String name) {
            return false;
        }

        @Override
        public void add(LitemallRole role) {
            this.added = role;
        }

        @Override
        public void updateById(LitemallRole role) {
            this.updated = role;
        }

        @Override
        public void deleteById(Integer id) {
            this.deletedId = id;
        }

        @Override
        public LitemallRole findById(Integer id) {
            LitemallRole role = new LitemallRole();
            role.setId(id);
            role.setName("运营角色");
            return role;
        }
    }

    private static class StubPermissionService extends LitemallPermissionService {
        boolean superPermission;
        boolean callerSuperPermission;
        Set<String> callerPermissions = new HashSet<>();
        Integer deletedRoleId;
        List<LitemallPermission> addedPermissions = new ArrayList<>();

        @Override
        public boolean checkSuperPermission(Integer roleId) {
            return superPermission;
        }

        @Override
        public boolean checkSuperPermission(List<Integer> roleIds) {
            return callerSuperPermission;
        }

        @Override
        public Set<String> queryByRoleId(List<Integer> roleIds) {
            return new HashSet<>(callerPermissions);
        }

        @Override
        public void deleteByRoleId(Integer roleId) {
            this.deletedRoleId = roleId;
        }

        @Override
        public void add(LitemallPermission permission) {
            addedPermissions.add(permission);
        }
    }

    private static class StubAdminService extends LitemallAdminService {
        @Override
        public List<LitemallAdmin> all() {
            return Collections.emptyList();
        }
    }

    private static class RecordingLogHelper extends LogHelper {
        final List<String> entries = new ArrayList<>();

        @Override
        public void logAuthSucceed(String action, String result) {
            entries.add("OK|" + action + "|" + result);
        }

        @Override
        public void logAuthFail(String action, String error) {
            entries.add("FAIL|" + action + "|" + error);
        }
    }

    private AdminRoleController controller;
    private StubRoleService roleService;
    private StubPermissionService permissionService;
    private RecordingLogHelper logHelper;

    @BeforeEach
    public void setUp() {
        controller = new AdminRoleController();
        roleService = new StubRoleService();
        permissionService = new StubPermissionService();
        permissionService.callerPermissions.addAll(Arrays.asList(
                "admin:role:permission:update", "admin:order:list", "admin:order:read"));
        logHelper = new RecordingLogHelper();
        ReflectionTestUtils.setField(controller, "roleService", roleService);
        ReflectionTestUtils.setField(controller, "permissionService", permissionService);
        ReflectionTestUtils.setField(controller, "adminService", new StubAdminService());
        ReflectionTestUtils.setField(controller, "logHelper", logHelper);
        // 不启动 Spring 容器，直接注入系统权限白名单
        ReflectionTestUtils.setField(controller, "systemPermissions", Collections.emptyList());
        ReflectionTestUtils.setField(controller, "systemPermissionsString", new HashSet<>(Arrays.asList(
                "admin:role:permission:update", "admin:order:list", "admin:order:read",
                "admin:goods:delete")));

        DefaultSecurityManager securityManager = new DefaultSecurityManager();
        ThreadContext.bind(securityManager);
        LitemallAdmin caller = new LitemallAdmin();
        caller.setId(1);
        caller.setRoleIds(new Integer[]{2});
        PrincipalCollection principals = new SimplePrincipalCollection(caller, "adminRealm");
        Subject subject = new Subject.Builder(securityManager).principals(principals).authenticated(true).buildSubject();
        ThreadContext.bind(subject);
    }

    @AfterEach
    public void tearDown() {
        ThreadContext.unbindSubject();
        ThreadContext.unbindSecurityManager();
    }

    @SuppressWarnings("unchecked")
    private static int errno(Object response) {
        return (Integer) ((Map<String, Object>) response).get("errno");
    }

    private static LitemallRole role(String name) {
        LitemallRole role = new LitemallRole();
        role.setId(2);
        role.setName(name);
        return role;
    }

    @Test
    public void createRoleIsAudited() {
        Object response = controller.create(role("运营角色"));

        assertEquals(0, errno(response));
        assertEquals(1, logHelper.entries.size());
        assertEquals("OK|添加角色|运营角色", logHelper.entries.get(0));
    }

    @Test
    public void updateRoleIsAudited() {
        Object response = controller.update(role("运营角色"));

        assertEquals(0, errno(response));
        assertEquals(1, logHelper.entries.size());
        assertEquals("OK|编辑角色|运营角色", logHelper.entries.get(0));
    }

    @Test
    public void deleteRoleIsAudited() {
        Object response = controller.delete(role("运营角色"));

        assertEquals(0, errno(response));
        assertEquals(Integer.valueOf(2), roleService.deletedId);
        assertEquals(1, logHelper.entries.size());
        assertEquals("OK|删除角色|运营角色", logHelper.entries.get(0));
    }

    @Test
    public void permissionChangeIsAudited() {
        String body = "{\"roleId\":2,\"permissions\":[\"admin:order:list\",\"admin:order:read\"]}";

        Object response = controller.updatePermissions(body);

        assertEquals(0, errno(response));
        assertEquals(Integer.valueOf(2), permissionService.deletedRoleId);
        assertEquals(2, permissionService.addedPermissions.size());
        assertEquals(1, logHelper.entries.size());
        assertEquals("OK|变更角色权限|角色ID 2 授权 2 项", logHelper.entries.get(0));
    }

    @Test
    public void superPermissionChangeRejectedAndAudited() {
        permissionService.superPermission = true;
        String body = "{\"roleId\":1,\"permissions\":[\"admin:order:list\"]}";

        Object response = controller.updatePermissions(body);

        assertEquals(641, errno(response));
        assertEquals(1, logHelper.entries.size());
        assertTrue(logHelper.entries.get(0).startsWith("FAIL|变更角色权限|"),
                "拒绝超级权限变更应记失败审计");
        assertEquals(null, permissionService.deletedRoleId, "拒绝后不应删除既有授权");
        assertTrue(permissionService.addedPermissions.isEmpty(), "拒绝后不应写入新授权");
    }

    @Test
    public void wildcardPermissionIsRejected() {
        String body = "{\"roleId\":2,\"permissions\":[\"*\"]}";

        Object response = controller.updatePermissions(body);

        assertEquals(402, errno(response));
        assertEquals(null, permissionService.deletedRoleId, "拒绝后不应删除既有授权");
        assertTrue(permissionService.addedPermissions.isEmpty(), "拒绝后不应写入通配符权限");
    }

    @Test
    public void nonSuperAdminCannotGrantPermissionsBeyondOwn() {
        // admin:goods:delete 属于系统权限，但未授予当前调用者
        String body = "{\"roleId\":2,\"permissions\":[\"admin:order:list\",\"admin:goods:delete\"]}";

        Object response = controller.updatePermissions(body);

        assertEquals(506, errno(response));
        assertEquals(null, permissionService.deletedRoleId);
        assertTrue(permissionService.addedPermissions.isEmpty());
        assertTrue(logHelper.entries.get(0).startsWith("FAIL|变更角色权限|"),
                "越权授权应记失败审计");
    }

    @Test
    public void superAdminCanGrantAnySystemPermission() {
        permissionService.callerSuperPermission = true;
        String body = "{\"roleId\":2,\"permissions\":[\"admin:goods:delete\",\"admin:order:list\"]}";

        Object response = controller.updatePermissions(body);

        assertEquals(0, errno(response));
        assertEquals(2, permissionService.addedPermissions.size());
    }
}