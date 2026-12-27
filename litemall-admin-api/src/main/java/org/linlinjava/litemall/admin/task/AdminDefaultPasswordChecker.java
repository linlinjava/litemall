package org.linlinjava.litemall.admin.task;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.util.bcrypt.BCryptPasswordEncoder;
import org.linlinjava.litemall.db.domain.LitemallAdmin;
import org.linlinjava.litemall.db.service.LitemallAdminService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动默认口令检测：初始化脚本自带演示账号与默认口令，生产部署后若未修改，
 * 即成为攻击者现成的登录入口。应用启动完成后扫描全部管理员账号，
 * 对仍使用已知默认口令的账号输出 WARN 日志并提示改密。
 *
 * 设计取舍：
 * - 只告警不阻断启动，避免演示/开发环境因种子数据无法拉起；
 * - 检测采用 BCrypt 单向匹配，不存储、不输出任何明文口令；
 * - 空哈希与畸形哈希由编码器安全返回 false，不会中断启动流程。
 */
@Component
public class AdminDefaultPasswordChecker implements ApplicationRunner {

    private static final Log logger = LogFactory.getLog(AdminDefaultPasswordChecker.class);

    /** 种子账号默认口令，含上游版本沿用的已知默认口令（攻击者字典必收录） */
    private static final String[] DEFAULT_PASSWORDS = {"admin123", "admin123456", "promotion123", "mall123"};

    private final LitemallAdminService adminService;

    public AdminDefaultPasswordChecker(LitemallAdminService adminService) {
        this.adminService = adminService;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> accounts = findDefaultPasswordAccounts(adminService.all());
        if (!accounts.isEmpty()) {
            logger.warn("检测到以下管理员账号仍在使用默认口令: " + accounts
                    + "。请立即登录管理后台重置为强密码（系统管理-管理员管理），生产环境切勿保留默认口令。");
        }
    }

    /**
     * 返回仍使用默认口令的账号用户名列表。
     * 任一已知默认口令命中即计入，单个账号只报告一次。
     */
    static List<String> findDefaultPasswordAccounts(List<LitemallAdmin> admins) {
        List<String> result = new ArrayList<>();
        if (admins == null) {
            return result;
        }
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        for (LitemallAdmin admin : admins) {
            String hash = admin.getPassword();
            if (hash == null || hash.isEmpty()) {
                continue;
            }
            for (String defaultPassword : DEFAULT_PASSWORDS) {
                if (encoder.matches(defaultPassword, hash)) {
                    result.add(admin.getUsername());
                    break;
                }
            }
        }
        return result;
    }
}