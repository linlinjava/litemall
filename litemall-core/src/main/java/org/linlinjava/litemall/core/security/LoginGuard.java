package org.linlinjava.litemall.core.security;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 登录防爆破守卫：为各登录入口提供统一的 IP 限速、账号锁定与渐进延迟，
 * 供微信端登录复用；语义与管理端 AdminAuthController 保持一致。
 * <p>
 * 语义与 AdminAuthController 一致：
 * <ul>
 *   <li>IP 限速：60 秒窗口内最多 10 次尝试（空闲超过窗口后计数重置），不论成败；</li>
 *   <li>账号锁定：连续失败 5 次锁定 15 分钟，到期自动解锁，登录成功清零；</li>
 *   <li>渐进延迟：失败次数 × 300ms，上限 3000ms，增大在线爆破时间成本。</li>
 * </ul>
 * 注意：内存态计数适用于单实例部署；多实例部署需替换为 Redis 等共享存储。
 * 调用方应为账号 key 添加业务前缀（如 "wx:" + username），避免跨入口计数串扰。
 */
@Component
public class LoginGuard {

    /** 同账号连续登录失败锁定阈值（次） */
    public static final int ACCOUNT_FAIL_LOCK_THRESHOLD = 5;
    /** 账号锁定时长（毫秒）：15 分钟 */
    public static final long ACCOUNT_LOCK_MILLIS = 15 * 60 * 1000L;
    /** 同 IP 登录尝试统计窗口（毫秒）：60 秒 */
    public static final long IP_WINDOW_MILLIS = 60 * 1000L;
    /** 窗口内同 IP 最大登录尝试次数 */
    public static final int IP_WINDOW_MAX_ATTEMPTS = 10;
    /** 登录失败基础延迟（毫秒），随失败次数递增 */
    private static final long FAIL_DELAY_BASE_MILLIS = 300L;
    /** 登录失败最大延迟（毫秒） */
    private static final long FAIL_DELAY_MAX_MILLIS = 3000L;

    /**
     * 失败/尝试计数记录（次数 + 最后更新时间，用于过期清理）
     */
    private static class FailRecord {
        int count;
        long lastAt;

        FailRecord(int count, long lastAt) {
            this.count = count;
            this.lastAt = lastAt;
        }
    }

    /** 账号失败计数（用于账号锁定），key 为带业务前缀的账号标识 */
    private final Map<String, FailRecord> accountFailMap = new HashMap<>();
    /** IP 登录尝试计数（用于 IP 限速），key 为可信客户端 IP */
    private final Map<String, FailRecord> ipAttemptMap = new HashMap<>();

    /**
     * 记录一次 IP 登录尝试，并判断是否超出窗口内尝试上限。
     *
     * @return true 表示已被限流
     */
    public synchronized boolean registerIpAttempt(String ip) {
        String key = (ip == null || ip.isEmpty()) ? "unknown" : ip;
        long now = System.currentTimeMillis();
        pruneStale(ipAttemptMap, IP_WINDOW_MILLIS, now);
        FailRecord rec = ipAttemptMap.get(key);
        if (rec == null) {
            ipAttemptMap.put(key, new FailRecord(1, now));
            return false;
        }
        if (now - rec.lastAt > IP_WINDOW_MILLIS) {
            rec.count = 1;
            rec.lastAt = now;
            return false;
        }
        rec.count++;
        rec.lastAt = now;
        return rec.count > IP_WINDOW_MAX_ATTEMPTS;
    }

    /**
     * 判断账号是否因连续登录失败被锁定（锁定到期自动解锁）。
     */
    public synchronized boolean isAccountLocked(String account) {
        long now = System.currentTimeMillis();
        pruneStale(accountFailMap, ACCOUNT_LOCK_MILLIS, now);
        FailRecord rec = accountFailMap.get(account);
        if (rec == null) {
            return false;
        }
        if (now - rec.lastAt >= ACCOUNT_LOCK_MILLIS) {
            accountFailMap.remove(account);
            return false;
        }
        return rec.count >= ACCOUNT_FAIL_LOCK_THRESHOLD;
    }

    /**
     * 记录一次账号登录失败，返回连续失败次数。
     */
    public synchronized int recordAccountFail(String account) {
        long now = System.currentTimeMillis();
        FailRecord rec = accountFailMap.get(account);
        if (rec == null || now - rec.lastAt >= ACCOUNT_LOCK_MILLIS) {
            rec = new FailRecord(0, now);
            accountFailMap.put(account, rec);
        }
        rec.count++;
        rec.lastAt = now;
        return rec.count;
    }

    /**
     * 登录成功：清空该账号与该 IP 的失败/尝试计数。
     */
    public synchronized void recordSuccess(String account, String ip) {
        accountFailMap.remove(account);
        if (ip != null && !ip.isEmpty()) {
            ipAttemptMap.remove(ip);
        }
    }

    /**
     * 清除指定账号的失败计数并解锁（供外部调用，例如重置密码后）。
     */
    public synchronized void clearAccountLock(String account) {
        if (account != null && !account.isEmpty()) {
            accountFailMap.remove(account);
        }
    }

    /**
     * 登录失败延迟：随失败次数递增，增大在线爆破的时间成本（上限保护）。
     */
    public void applyFailDelay(int failCount) {
        long delay = Math.min((long) failCount * FAIL_DELAY_BASE_MILLIS, FAIL_DELAY_MAX_MILLIS);
        if (delay <= 0) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 清理长时间无更新的计数记录，防止内存无限增长。
     */
    private static void pruneStale(Map<String, FailRecord> map, long ttlMillis, long now) {
        if (map.size() < 1024) {
            return;
        }
        map.values().removeIf(rec -> now - rec.lastAt >= ttlMillis);
    }
}