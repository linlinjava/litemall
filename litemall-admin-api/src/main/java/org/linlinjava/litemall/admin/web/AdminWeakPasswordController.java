package org.linlinjava.litemall.admin.web;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.linlinjava.litemall.admin.annotation.RequiresPermissionsDesc;
import org.linlinjava.litemall.admin.service.LogHelper;
import org.linlinjava.litemall.admin.util.AdminResponseCode;
import org.linlinjava.litemall.core.util.JacksonUtil;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.core.validator.Order;
import org.linlinjava.litemall.core.validator.Sort;
import org.linlinjava.litemall.db.domain.LitemallWeakPassword;
import org.linlinjava.litemall.db.service.LitemallWeakPasswordService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.validation.constraints.NotNull;
import java.util.List;

@RestController
@RequestMapping("/admin/weakPassword")
@Validated
public class AdminWeakPasswordController {
    private final Log logger = LogFactory.getLog(AdminWeakPasswordController.class);

    @Autowired
    private LitemallWeakPasswordService weakPasswordService;
    @Autowired
    private LogHelper logHelper;

    @RequiresPermissions("admin:weakPassword:list")
    @RequiresPermissionsDesc(menu = {"系统管理", "弱口令管理"}, button = "查询")
    @GetMapping("/list")
    public Object list(String password,
                       @RequestParam(defaultValue = "1") Integer page,
                       @RequestParam(defaultValue = "10") Integer limit,
                       @Sort @RequestParam(defaultValue = "add_time") String sort,
                       @Order @RequestParam(defaultValue = "desc") String order) {
        List<LitemallWeakPassword> list = weakPasswordService.querySelective(password, page, limit, sort, order);
        return ResponseUtil.okList(list);
    }

    @RequiresPermissions("admin:weakPassword:create")
    @RequiresPermissionsDesc(menu = {"系统管理", "弱口令管理"}, button = "添加")
    @PostMapping("/create")
    public Object create(@RequestBody LitemallWeakPassword weakPassword) {
        String password = weakPassword.getPassword();
        if (StringUtils.isEmpty(password)) {
            return ResponseUtil.badArgument();
        }

        // 检查是否已存在
        if (weakPasswordService.existsByPassword(password)) {
            return ResponseUtil.fail(AdminResponseCode.WEAK_PASSWORD_EXISTS, "该弱口令已存在");
        }

        weakPasswordService.add(weakPassword);
        logHelper.logAuthSucceed("添加弱口令", password);
        return ResponseUtil.ok(weakPassword);
    }

    @RequiresPermissions("admin:weakPassword:read")
    @RequiresPermissionsDesc(menu = {"系统管理", "弱口令管理"}, button = "详情")
    @GetMapping("/read")
    public Object read(@NotNull Integer id) {
        LitemallWeakPassword weakPassword = weakPasswordService.findById(id);
        return ResponseUtil.ok(weakPassword);
    }

    @RequiresPermissions("admin:weakPassword:update")
    @RequiresPermissionsDesc(menu = {"系统管理", "弱口令管理"}, button = "编辑")
    @PostMapping("/update")
    public Object update(@RequestBody LitemallWeakPassword weakPassword) {
        if (weakPassword.getId() == null) {
            return ResponseUtil.badArgument();
        }
        String password = weakPassword.getPassword();
        if (StringUtils.isEmpty(password)) {
            return ResponseUtil.badArgument();
        }

        // 检查是否已存在（排除自身）
        LitemallWeakPassword existing = weakPasswordService.findById(weakPassword.getId());
        if (existing == null) {
            return ResponseUtil.badArgumentValue();
        }
        if (!password.equals(existing.getPassword()) && weakPasswordService.existsByPassword(password)) {
            return ResponseUtil.fail(AdminResponseCode.WEAK_PASSWORD_EXISTS, "该弱口令已存在");
        }

        if (weakPasswordService.updateById(weakPassword) == 0) {
            return ResponseUtil.updatedDataFailed();
        }
        logHelper.logAuthSucceed("编辑弱口令", password);
        return ResponseUtil.ok(weakPassword);
    }

    @RequiresPermissions("admin:weakPassword:delete")
    @RequiresPermissionsDesc(menu = {"系统管理", "弱口令管理"}, button = "删除")
    @PostMapping("/delete")
    public Object delete(@RequestBody LitemallWeakPassword weakPassword) {
        Integer id = weakPassword.getId();
        if (id == null) {
            return ResponseUtil.badArgument();
        }
        weakPasswordService.deleteById(id);
        logHelper.logAuthSucceed("删除弱口令", "id:" + id);
        return ResponseUtil.ok();
    }

    /**
     * 批量添加弱口令
     */
    @RequiresPermissions("admin:weakPassword:batchCreate")
    @RequiresPermissionsDesc(menu = {"系统管理", "弱口令管理"}, button = "批量添加")
    @PostMapping("/batchCreate")
    public Object batchCreate(@RequestBody List<String> passwords) {
        if (passwords == null || passwords.isEmpty()) {
            return ResponseUtil.badArgument();
        }

        int successCount = 0;
        int skipCount = 0;
        for (String password : passwords) {
            if (StringUtils.isEmpty(password)) {
                continue;
            }
            if (weakPasswordService.existsByPassword(password)) {
                skipCount++;
                continue;
            }
            LitemallWeakPassword wp = new LitemallWeakPassword();
            wp.setPassword(password);
            weakPasswordService.add(wp);
            successCount++;
        }

        logger.info("批量添加弱口令完成，成功:" + successCount + "，跳过:" + skipCount);
        logHelper.logAuthSucceed("批量添加弱口令", "成功:" + successCount + ",跳过:" + skipCount);
        return ResponseUtil.ok(successCount);
    }

    /**
     * 检查密码是否为弱口令（公共接口，登录后即可使用）
     */
    @PostMapping("/check")
    public Object check(@RequestBody String body) {
        String password = JacksonUtil.parseString(body, "password");
        if (StringUtils.isEmpty(password)) {
            return ResponseUtil.badArgument();
        }
        boolean weak = weakPasswordService.isWeakPassword(password);
        return ResponseUtil.ok(weak);
    }
}