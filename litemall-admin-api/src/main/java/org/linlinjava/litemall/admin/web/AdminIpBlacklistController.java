package org.linlinjava.litemall.admin.web;

import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.linlinjava.litemall.admin.annotation.RequiresPermissionsDesc;
import org.linlinjava.litemall.core.cache.IpBlacklistManager;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.core.validator.Order;
import org.linlinjava.litemall.core.validator.Sort;
import org.linlinjava.litemall.db.domain.LitemallIpBlacklist;
import org.linlinjava.litemall.db.service.LitemallIpBlacklistService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/admin/blacklist")
@Validated
public class AdminIpBlacklistController {

    @Autowired
    private LitemallIpBlacklistService litemallIpBlacklistService;

    @RequiresPermissions("admin:blacklist:list")
    @RequiresPermissionsDesc(menu = {"系统管理", "IP黑名单"}, button = "查询")
    @GetMapping("/list")
    public Object list(String ip, Byte type, Byte status,
                       @RequestParam(defaultValue = "1") Integer page,
                       @RequestParam(defaultValue = "10") Integer limit,
                       @Sort @RequestParam(defaultValue = "add_time") String sort,
                       @Order @RequestParam(defaultValue = "desc") String order) {
        List<LitemallIpBlacklist> blacklistList = litemallIpBlacklistService.querySelective(ip, type, status, page, limit, sort, order);
        return ResponseUtil.okList(blacklistList);
    }

    @RequiresPermissions("admin:blacklist:read")
    @RequiresPermissionsDesc(menu = {"系统管理", "IP黑名单"}, button = "详情")
    @GetMapping("/read")
    public Object read(@RequestParam Integer id) {
        LitemallIpBlacklist blacklist = litemallIpBlacklistService.findById(id);
        if (blacklist == null) {
            return ResponseUtil.fail(404, "记录不存在");
        }
        return ResponseUtil.ok(blacklist);
    }

    @RequiresPermissions("admin:blacklist:create")
    @RequiresPermissionsDesc(menu = {"系统管理", "IP黑名单"}, button = "添加")
    @PostMapping("/create")
    public Object create(@RequestBody LitemallIpBlacklist blacklist) {
        if (blacklist.getIp() == null || blacklist.getIp().isEmpty()) {
            return ResponseUtil.fail(400, "IP地址不能为空");
        }

        LocalDateTime expireTime = blacklist.getExpireTime();
        String reason = blacklist.getReason() != null ? blacklist.getReason() : "手动封禁";

        LitemallIpBlacklist result = litemallIpBlacklistService.addManual(blacklist.getIp(), reason, null);
        if (result == null) {
            return ResponseUtil.fail(400, "添加失败");
        }

        // 如果指定了过期时间，则更新
        if (expireTime != null) {
            litemallIpBlacklistService.updateExpireTime(result.getId(), expireTime);
            result = litemallIpBlacklistService.findById(result.getId());
        }

        IpBlacklistManager.add(result.getIp(), result);

        return ResponseUtil.ok(result);
    }

    @RequiresPermissions("admin:blacklist:delete")
    @RequiresPermissionsDesc(menu = {"系统管理", "IP黑名单"}, button = "删除")
    @PostMapping("/delete")
    public Object delete(@RequestBody LitemallIpBlacklist blacklist) {
        if (blacklist.getId() == null) {
            return ResponseUtil.fail(400, "ID不能为空");
        }

        LitemallIpBlacklist ipBlacklist = litemallIpBlacklistService.findById(blacklist.getId());
        if (ipBlacklist == null) {
            return ResponseUtil.fail(400, "记录不存在");
        }

        boolean success = litemallIpBlacklistService.deleteById(blacklist.getId());
        if (!success) {
            return ResponseUtil.fail(400, "删除失败");
        }

        IpBlacklistManager.rm(ipBlacklist.getIp());

        return ResponseUtil.ok();
    }

    @RequiresPermissions("admin:blacklist:release")
    @RequiresPermissionsDesc(menu = {"系统管理", "IP黑名单"}, button = "解封")
    @PostMapping("/release")
    public Object release(@RequestBody LitemallIpBlacklist blacklist) {
        if (blacklist.getId() == null) {
            return ResponseUtil.fail(400, "ID不能为空");
        }

        LitemallIpBlacklist ipBlacklist = litemallIpBlacklistService.findById(blacklist.getId());
        if (ipBlacklist == null) {
            return ResponseUtil.fail(400, "记录不存在");
        }

        boolean success = litemallIpBlacklistService.updateStatusReleased(blacklist.getId());
        if (!success) {
            return ResponseUtil.fail(400, "解封失败");
        }

        // 解封后移出内存黑名单
        IpBlacklistManager.rm(ipBlacklist.getIp());

        return ResponseUtil.ok();
    }

    @RequiresPermissions("admin:blacklist:update")
    @RequiresPermissionsDesc(menu = {"系统管理", "IP黑名单"}, button = "更新")
    @PostMapping("/update")
    public Object update(@RequestBody LitemallIpBlacklist blacklist) {
        if (blacklist.getId() == null) {
            return ResponseUtil.fail(400, "ID不能为空");
        }

        boolean success = litemallIpBlacklistService.updateExpireTime(blacklist.getId(), blacklist.getExpireTime());
        if (!success) {
            return ResponseUtil.fail(400, "更新失败");
        }

        LitemallIpBlacklist updated = litemallIpBlacklistService.findById(blacklist.getId());
        IpBlacklistManager.add(updated.getIp(), updated);

        return ResponseUtil.ok();
    }
}