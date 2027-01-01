package org.linlinjava.litemall.admin.web;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.apache.shiro.session.mgt.SessionManager;
import org.apache.shiro.subject.Subject;
import org.linlinjava.litemall.admin.annotation.RequiresPermissionsDesc;
import org.linlinjava.litemall.admin.service.LogHelper;
import org.linlinjava.litemall.admin.shiro.AdminWebSessionManager;
import org.linlinjava.litemall.core.util.JacksonUtil;
import org.linlinjava.litemall.core.util.RegexUtil;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.core.util.bcrypt.BCryptPasswordEncoder;
import org.linlinjava.litemall.core.validator.Order;
import org.linlinjava.litemall.core.validator.Sort;
import org.linlinjava.litemall.db.domain.LitemallAdmin;
import org.linlinjava.litemall.db.service.LitemallAdminService;
import org.linlinjava.litemall.db.service.LitemallWeakPasswordService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.validation.constraints.NotNull;
import java.util.Arrays;
import java.util.List;

import static org.linlinjava.litemall.admin.util.AdminResponseCode.*;

@RestController
@RequestMapping("/admin/admin")
@Validated
public class AdminAdminController {
    private final Log logger = LogFactory.getLog(AdminAdminController.class);

    @Autowired
    private LitemallAdminService adminService;
    @Autowired
    private LogHelper logHelper;
    @Autowired
    private LitemallWeakPasswordService weakPasswordService;
    @Autowired
    private SessionManager sessionManager;

    @RequiresPermissions("admin:admin:list")
    @RequiresPermissionsDesc(menu = {"系统管理", "管理员管理"}, button = "查询")
    @GetMapping("/list")
    public Object list(String username,
                       @RequestParam(defaultValue = "1") Integer page,
                       @RequestParam(defaultValue = "10") Integer limit,
                       @Sort @RequestParam(defaultValue = "add_time") String sort,
                       @Order @RequestParam(defaultValue = "desc") String order) {
        List<LitemallAdmin> adminList = adminService.querySelective(username, page, limit, sort, order);
        return ResponseUtil.okList(adminList);
    }

    private Object validate(LitemallAdmin admin) {
        String name = admin.getUsername();
        if (StringUtils.isEmpty(name)) {
            return ResponseUtil.badArgument();
        }
        if (!RegexUtil.isUsername(name)) {
            return ResponseUtil.fail(ADMIN_INVALID_NAME, "管理员名称不符合规定");
        }
        String password = admin.getPassword();
        if (StringUtils.isEmpty(password) || password.length() < 6) {
            return ResponseUtil.fail(ADMIN_INVALID_PASSWORD, "管理员密码长度不能小于6");
        }
        return null;
    }

    @RequiresPermissions("admin:admin:create")
    @RequiresPermissionsDesc(menu = {"系统管理", "管理员管理"}, button = "添加")
    @PostMapping("/create")
    public Object create(@RequestBody LitemallAdmin admin) {
        Object error = validate(admin);
        if (error != null) {
            return error;
        }

        String rawPassword = admin.getPassword();
        if (weakPasswordService.isWeakPassword(rawPassword)) {
            return ResponseUtil.fail(PASSWORD_IS_WEAK, "密码为弱口令，请设置更安全的密码");
        }

        String username = admin.getUsername();
        List<LitemallAdmin> adminList = adminService.findAdmin(username);
        if (adminList.size() > 0) {
            return ResponseUtil.fail(ADMIN_NAME_EXIST, "管理员已经存在");
        }

        // 白名单映射：仅允许写入以下字段，防止 Mass Assignment 越权提权
        LitemallAdmin newAdmin = new LitemallAdmin();
        newAdmin.setUsername(username);
        newAdmin.setAvatar(admin.getAvatar());

        // 角色指派：仅超级管理员可设置；非超管提交的 roleIds 将被忽略
        if (admin.getRoleIds() != null && isSuperAdmin()) {
            newAdmin.setRoleIds(admin.getRoleIds());
        }

        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        newAdmin.setPassword(encoder.encode(rawPassword));
        adminService.add(newAdmin);
        logHelper.logAuthSucceed("添加管理员", username);
        return ResponseUtil.ok(newAdmin);
    }

    @RequiresPermissions("admin:admin:read")
    @RequiresPermissionsDesc(menu = {"系统管理", "管理员管理"}, button = "详情")
    @GetMapping("/read")
    public Object read(@NotNull Integer id) {
        LitemallAdmin admin = adminService.findById(id);
        return ResponseUtil.ok(admin);
    }

    @RequiresPermissions("admin:admin:update")
    @RequiresPermissionsDesc(menu = {"系统管理", "管理员管理"}, button = "编辑")
    @PostMapping("/update")
    public Object update(@RequestBody LitemallAdmin admin) {
        Object error = validate(admin);
        if (error != null) {
            return error;
        }

        Integer anotherAdminId = admin.getId();
        if (anotherAdminId == null) {
            return ResponseUtil.badArgument();
        }

        // 白名单映射：仅允许修改以下字段，防止 Mass Assignment 越权提权；
        // 不允许管理员通过编辑接口修改密码
        LitemallAdmin updated = new LitemallAdmin();
        updated.setId(anotherAdminId);
        updated.setUsername(admin.getUsername());
        updated.setAvatar(admin.getAvatar());

        // 角色变更：仅超级管理员可修改；非超管提交的 roleIds 将被忽略，防止越权提权
        if (admin.getRoleIds() != null && isSuperAdmin()) {
            updated.setRoleIds(admin.getRoleIds());
        }

        if (adminService.updateById(updated) == 0) {
            return ResponseUtil.updatedDataFailed();
        }

        logHelper.logAuthSucceed("编辑管理员", admin.getUsername());
        return ResponseUtil.ok(updated);
    }

    private LitemallAdmin getCurrentAdmin() {
        Subject currentUser = SecurityUtils.getSubject();
        return (LitemallAdmin) currentUser.getPrincipal();
    }

    /**
     * 判断当前登录管理员是否为超级管理员（角色ID包含1）
     */
    private boolean isSuperAdmin() {
        Integer[] roleIds = getCurrentAdmin().getRoleIds();
        return roleIds != null && Arrays.stream(roleIds).anyMatch(i -> i == 1);
    }

    /**
     * 超级管理员重置其他管理员密码
     * <p>仅限超级管理员（角色ID=1）使用，不允许重置自己的密码。</p>
     * <p>密码强度要求：长度8-32位，必须包含大写字母、小写字母、数字、特殊字符至少三种组合。</p>
     */
    @RequiresPermissions("admin:admin:resetPassword")
    @RequiresPermissionsDesc(menu = {"系统管理", "管理员管理"}, button = "重置密码")
    @PostMapping("/resetPassword")
    public Object resetPassword(@RequestBody String body) {
        Integer targetAdminId = JacksonUtil.parseInteger(body, "id");
        String newPassword = JacksonUtil.parseString(body, "password");

        if (targetAdminId == null || StringUtils.isEmpty(newPassword)) {
            return ResponseUtil.badArgument();
        }

        // 1. 检查当前操作者是否为超级管理员（角色ID包含1）
        if (!isSuperAdmin()) {
            return ResponseUtil.fail(ADMIN_RESET_PASSWORD_NOT_ALLOWED, "仅超级管理员可执行此操作");
        }
        LitemallAdmin currentAdmin = getCurrentAdmin();

        // 2. 不允许重置自己的密码（通过个人中心修改）
        if (currentAdmin.getId().equals(targetAdminId)) {
            return ResponseUtil.fail(ADMIN_RESET_PASSWORD_NOT_ALLOWED, "不能重置自己的密码，请通过个人中心修改");
        }

        // 3. 检查目标管理员是否存在
        LitemallAdmin targetAdmin = adminService.findById(targetAdminId);
        if (targetAdmin == null) {
            return ResponseUtil.badArgumentValue();
        }

        // 4. 密码强度校验
        String strengthError = checkPasswordStrength(newPassword);
        if (strengthError != null) {
            return ResponseUtil.fail(ADMIN_INVALID_PASSWORD_STRENGTH, strengthError);
        }

        // 5. 弱口令检查
        if (weakPasswordService.isWeakPassword(newPassword)) {
            return ResponseUtil.fail(PASSWORD_IS_WEAK, "密码为弱口令，请设置更安全的密码");
        }

        // 6. 加密并更新密码
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        targetAdmin.setPassword(encoder.encode(newPassword));
        adminService.updateById(targetAdmin);

        // 7. 清除该管理员上次登录 IP 的尝试计数与账号失败锁定，避免重置后无法立即登录
        if (targetAdmin.getLastLoginIp() != null && !targetAdmin.getLastLoginIp().isEmpty()) {
            AdminAuthController.clearLoginFailCount(targetAdmin.getLastLoginIp());
        }
        AdminAuthController.clearAccountLock(targetAdmin.getUsername());

        logHelper.logAuthSucceed("重置管理员密码", targetAdmin.getUsername());
        return ResponseUtil.ok();
    }

    /**
     * 密码强度校验
     * <p>要求：长度8-32位，必须包含大写字母、小写字母、数字、特殊字符中至少三种组合。</p>
     *
     * @param password 待校验的明文密码
     * @return null 表示通过校验，否则返回错误提示信息
     */
    private String checkPasswordStrength(String password) {
        if (password == null) {
            return "密码不能为空";
        }

        int length = password.length();
        if (length < 8) {
            return "密码长度不能少于8位";
        }
        if (length > 32) {
            return "密码长度不能超过32位";
        }

        int categories = 0;
        if (password.matches(".*[A-Z].*")) {
            categories++;
        }
        if (password.matches(".*[a-z].*")) {
            categories++;
        }
        if (password.matches(".*[0-9].*")) {
            categories++;
        }
        if (password.matches(".*[!@#$%^&*()_+\\-=\\[\\]{};':\"\\\\|,.<>\\/?`~].*")) {
            categories++;
        }

        if (categories < 3) {
            return "密码必须包含大写字母、小写字母、数字、特殊字符中至少三种组合";
        }

        return null;
    }

    @RequiresPermissions("admin:admin:delete")
    @RequiresPermissionsDesc(menu = {"系统管理", "管理员管理"}, button = "删除")
    @PostMapping("/delete")
    public Object delete(@RequestBody LitemallAdmin admin) {
        Integer anotherAdminId = admin.getId();
        if (anotherAdminId == null) {
            return ResponseUtil.badArgument();
        }

        // 管理员不能删除自身账号
        Subject currentUser = SecurityUtils.getSubject();
        LitemallAdmin currentAdmin = (LitemallAdmin) currentUser.getPrincipal();
        if (currentAdmin.getId().equals(anotherAdminId)) {
            return ResponseUtil.fail(ADMIN_DELETE_NOT_ALLOWED, "管理员不能删除自己账号");
        }

        adminService.deleteById(anotherAdminId);
        // 删除管理员后立即停用其全部活跃会话，防止旧令牌继续访问未声明权限的接口（CWE-863）
        if (sessionManager instanceof AdminWebSessionManager) {
            ((AdminWebSessionManager) sessionManager).stopSessionsForAdmin(anotherAdminId);
        }
        logHelper.logAuthSucceed("删除管理员", admin.getUsername());
        return ResponseUtil.ok();
    }
}
