package org.linlinjava.litemall.core.security;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 登录防爆破守卫单元测试：IP 限速、账号锁定、渐进延迟与过期解锁。
 * 纯内存逻辑，不依赖 Spring 上下文与数据库。
 */
public class LoginGuardTest {

    /** 通过反射把计数记录的最后更新时间拨回过去，模拟时间流逝 */
    private static void ageRecord(Map<String, ?> map, String key, long ageMillis) throws Exception {
        Object rec = map.get(key);
        Field lastAt = rec.getClass().getDeclaredField("lastAt");
        lastAt.setAccessible(true);
        lastAt.setLong(rec, System.currentTimeMillis() - ageMillis);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> internalMap(LoginGuard guard, String name) throws Exception {
        Field f = LoginGuard.class.getDeclaredField(name);
        f.setAccessible(true);
        return (Map<String, Object>) f.get(guard);
    }

    @Test
    public void ipRateLimitAllowsUpToThreshold() {
        LoginGuard guard = new LoginGuard();
        for (int i = 0; i < LoginGuard.IP_WINDOW_MAX_ATTEMPTS; i++) {
            assertFalse(guard.registerIpAttempt("1.2.3.4"), "第 " + (i + 1) + " 次尝试不应被限流");
        }
        assertTrue(guard.registerIpAttempt("1.2.3.4"), "超出窗口上限应被限流");
    }

    @Test
    public void ipRateLimitIsPerIp() {
        LoginGuard guard = new LoginGuard();
        for (int i = 0; i <= LoginGuard.IP_WINDOW_MAX_ATTEMPTS; i++) {
            guard.registerIpAttempt("1.2.3.4");
        }
        assertTrue(guard.registerIpAttempt("1.2.3.4"));
        assertFalse(guard.registerIpAttempt("5.6.7.8"), "其他 IP 不受影响");
    }

    @Test
    public void ipWindowResetsAfterIdle() throws Exception {
        LoginGuard guard = new LoginGuard();
        for (int i = 0; i <= LoginGuard.IP_WINDOW_MAX_ATTEMPTS; i++) {
            guard.registerIpAttempt("1.2.3.4");
        }
        assertTrue(guard.registerIpAttempt("1.2.3.4"));
        ageRecord(internalMap(guard, "ipAttemptMap"), "1.2.3.4", LoginGuard.IP_WINDOW_MILLIS + 1000);
        assertFalse(guard.registerIpAttempt("1.2.3.4"), "空闲超过窗口后计数应重置");
    }

    @Test
    public void nullIpFallsIntoUnknownBucket() {
        LoginGuard guard = new LoginGuard();
        for (int i = 0; i <= LoginGuard.IP_WINDOW_MAX_ATTEMPTS; i++) {
            guard.registerIpAttempt(null);
        }
        assertTrue(guard.registerIpAttempt(""), "null 与空串共用 unknown 桶");
    }

    @Test
    public void accountLocksAfterConsecutiveFailures() {
        LoginGuard guard = new LoginGuard();
        String account = "wx:alice";
        for (int i = 1; i < LoginGuard.ACCOUNT_FAIL_LOCK_THRESHOLD; i++) {
            assertEquals(i, guard.recordAccountFail(account));
            assertFalse(guard.isAccountLocked(account), "未达阈值不应锁定");
        }
        assertEquals(LoginGuard.ACCOUNT_FAIL_LOCK_THRESHOLD, guard.recordAccountFail(account));
        assertTrue(guard.isAccountLocked(account), "达到阈值应锁定");
    }

    @Test
    public void successClearsAccountAndIpCounters() {
        LoginGuard guard = new LoginGuard();
        String account = "wx:bob";
        for (int i = 0; i < LoginGuard.ACCOUNT_FAIL_LOCK_THRESHOLD; i++) {
            guard.recordAccountFail(account);
        }
        assertTrue(guard.isAccountLocked(account));
        guard.recordSuccess(account, "1.2.3.4");
        assertFalse(guard.isAccountLocked(account), "登录成功应解锁");
        assertEquals(1, guard.recordAccountFail(account), "成功后失败计数应从零重新累计");
    }

    @Test
    public void clearAccountLockUnlocks() {
        LoginGuard guard = new LoginGuard();
        String account = "wx:carol";
        for (int i = 0; i < LoginGuard.ACCOUNT_FAIL_LOCK_THRESHOLD; i++) {
            guard.recordAccountFail(account);
        }
        assertTrue(guard.isAccountLocked(account));
        guard.clearAccountLock(account);
        assertFalse(guard.isAccountLocked(account), "重置密码等场景应可外部解锁");
    }

    @Test
    public void lockExpiresAutomatically() throws Exception {
        LoginGuard guard = new LoginGuard();
        String account = "wx:dave";
        for (int i = 0; i < LoginGuard.ACCOUNT_FAIL_LOCK_THRESHOLD; i++) {
            guard.recordAccountFail(account);
        }
        assertTrue(guard.isAccountLocked(account));
        ageRecord(internalMap(guard, "accountFailMap"), account, LoginGuard.ACCOUNT_LOCK_MILLIS + 1000);
        assertFalse(guard.isAccountLocked(account), "锁定到期应自动解锁");
    }

    @Test
    public void failDelayScalesAndIsCapped() {
        LoginGuard guard = new LoginGuard();

        long start = System.currentTimeMillis();
        guard.applyFailDelay(0);
        assertTrue(System.currentTimeMillis() - start < 200, "0 次失败不应延迟");

        start = System.currentTimeMillis();
        guard.applyFailDelay(1);
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed >= 280 && elapsed < 1500, "1 次失败延迟约 300ms，实际 " + elapsed);

        start = System.currentTimeMillis();
        guard.applyFailDelay(100);
        elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed >= 2900 && elapsed < 4500, "延迟应封顶 3000ms，实际 " + elapsed);
    }
}