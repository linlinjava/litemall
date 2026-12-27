package org.linlinjava.litemall.admin.task;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.util.bcrypt.BCryptPasswordEncoder;
import org.linlinjava.litemall.db.domain.LitemallAdmin;
import org.linlinjava.litemall.db.service.LitemallAdminService;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动默认口令检测契约：
 * 以初始化脚本中的真实种子哈希为已知向量，验证默认口令账号被识别、
 * 强口令账号不误报、空/畸形哈希安全跳过，且检测流程不阻断应用启动。
 */
public class AdminDefaultPasswordCheckerTest {

    /** 与 litemall-db/sql/litemall_data.sql 种子数据一致的哈希（已知向量） */
    private static final String SEED_ADMIN_HASH = "$2a$10$.rEfyBb/GURD9P2p0fRg/OAJGloGNDkJS4lY0cQHeqDgsbdTylBpu";
    private static final String SEED_PROMOTION_HASH = "$2a$10$wDZLOLLnzZ1EFZ3ldZ1XFOUWDEX6TnQCUFdJz4g.PoMaLTzS8TjWq";
    private static final String SEED_MALL_HASH = "$2a$10$aCtsc4rG6KmxQ59.IkYse.oRyKuwQoU2CPCmxSdB.d5nXq6aw/z4O";

    private static LitemallAdmin admin(String username, String passwordHash) {
        LitemallAdmin admin = new LitemallAdmin();
        admin.setUsername(username);
        admin.setPassword(passwordHash);
        return admin;
    }

    @Test
    public void seedDefaultPasswordsAreDetected() {
        List<LitemallAdmin> admins = Arrays.asList(
                admin("admin123", SEED_ADMIN_HASH),
                admin("promotion123", SEED_PROMOTION_HASH),
                admin("mall123", SEED_MALL_HASH));

        List<String> flagged = AdminDefaultPasswordChecker.findDefaultPasswordAccounts(admins);

        assertEquals(Arrays.asList("admin123", "promotion123", "mall123"), flagged,
                "种子账号的默认口令应全部被识别");
    }

    @Test
    public void upstreamDefaultPasswordIsAlsoDetected() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        List<LitemallAdmin> admins = Collections.singletonList(
                admin("operator", encoder.encode("admin123456")));

        assertEquals(Collections.singletonList("operator"),
                AdminDefaultPasswordChecker.findDefaultPasswordAccounts(admins),
                "上游版本沿用的默认口令同样应被识别");
    }

    @Test
    public void strongPasswordIsNotFlagged() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        List<LitemallAdmin> admins = Collections.singletonList(
                admin("operator", encoder.encode("Xk9#mQ2$vL7p")));

        assertTrue(AdminDefaultPasswordChecker.findDefaultPasswordAccounts(admins).isEmpty(),
                "强口令账号不应误报");
    }

    @Test
    public void nullAndEmptyHashesAreSkipped() {
        List<LitemallAdmin> admins = Arrays.asList(
                admin("no-hash", null),
                admin("empty-hash", ""));

        assertTrue(AdminDefaultPasswordChecker.findDefaultPasswordAccounts(admins).isEmpty(),
                "空哈希应安全跳过");
        assertTrue(AdminDefaultPasswordChecker.findDefaultPasswordAccounts(null).isEmpty(),
                "空列表应安全返回");
    }

    @Test
    public void malformedHashIsSkipped() {
        List<LitemallAdmin> admins = Collections.singletonList(
                admin("legacy", "not-a-bcrypt-hash"));

        assertTrue(AdminDefaultPasswordChecker.findDefaultPasswordAccounts(admins).isEmpty(),
                "畸形哈希不应抛异常或误报");
    }

    @Test
    public void runWarnsButDoesNotBlockStartup() {
        LitemallAdminService stubService = new LitemallAdminService() {
            @Override
            public List<LitemallAdmin> all() {
                return Collections.singletonList(admin("admin123", SEED_ADMIN_HASH));
            }
        };
        AdminDefaultPasswordChecker checker = new AdminDefaultPasswordChecker(stubService);

        assertDoesNotThrow(() -> checker.run(null),
                "检测到默认口令只告警，不得阻断应用启动");
    }
}