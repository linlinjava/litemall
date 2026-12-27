package org.linlinjava.litemall.admin;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.admin.util.Permission;
import org.linlinjava.litemall.admin.util.PermissionUtil;
import org.linlinjava.litemall.admin.vo.PermVo;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 权限扫描契约：控制器上的 @RequiresPermissions 注解必须被完整扫描，
 * 这是管理端按钮级权限与前端权限树的数据来源。
 */
@H2SpringBootTest
public class PermissionTest {

    @Autowired
    private ApplicationContext context;

    @Test
    public void permissionScanCoversControllers() {
        List<Permission> permissionList = PermissionUtil.listPermission(context, "org.linlinjava.litemall.admin");
        assertFalse(permissionList.isEmpty(), "应扫描到控制器权限注解");

        boolean hasOrderList = permissionList.stream().anyMatch(p ->
                Arrays.asList(p.getRequiresPermissions().value()).contains("admin:order:list"));
        assertTrue(hasOrderList, "订单列表权限应在扫描结果中");

        List<PermVo> permVoList = PermissionUtil.listPermVo(permissionList);
        assertFalse(permVoList.isEmpty(), "权限树不应为空");
    }
}