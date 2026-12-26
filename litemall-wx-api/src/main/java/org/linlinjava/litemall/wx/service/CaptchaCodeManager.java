package org.linlinjava.litemall.wx.service;

import org.linlinjava.litemall.wx.dto.CaptchaItem;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 短信验证码缓存与频控。
 * <p>
 * 安全机制：
 * <ul>
 *   <li>验证码由 SecureRandom 生成（见 CharUtil），避免 java.util.Random 的可预测性；</li>
 *   <li>校验失败计数：同一验证码累计失败 5 次即作废，防在线穷举；</li>
 *   <li>一次性消费：校验成功立即移除，防有效期内重放；</li>
 *   <li>发送频控：同 IP 10 分钟内最多 5 次、同手机号每日最多 10 次、
 *       同手机号 60 秒重发冷却；</li>
 *   <li>常量时间比较，避免逐字节比较的时间侧信道；</li>
 *   <li>过期记录清理，防内存无限增长。</li>
 * </ul>
 * 注意：内存态计数适用于单实例部署；多实例部署需替换为 Redis 等共享存储。
 */
public class CaptchaCodeManager {

    /** 验证码有效期（分钟） */
    private static final int EXPIRE_MINUTES = 1;
    /** 同一验证码最大校验失败次数 */
    private static final int MAX_VERIFY_ATTEMPTS = 5;
    /** IP 发送频控窗口（毫秒）：10 分钟 */
    private static final long IP_WINDOW_MILLIS = 10 * 60 * 1000L;
    /** 窗口内同 IP 最大发送次数 */
    private static final int IP_WINDOW_MAX = 5;
    /** 同手机号每日发送上限 */
    private static final int PHONE_DAILY_MAX = 10;
    private static final long DAY_MILLIS = 24 * 60 * 60 * 1000L;

    /** trySend 返回码 */
    public static final int SEND_OK = 0;
    public static final int SEND_IP_LIMITED = 1;
    public static final int SEND_PHONE_DAILY_LIMITED = 2;
    public static final int SEND_COOLDOWN = 3;

    /** verifyCaptcha 返回码 */
    public static final int VERIFY_OK = 0;
    public static final int VERIFY_MISSING_OR_EXPIRED = 1;
    public static final int VERIFY_MISMATCH = 2;
    public static final int VERIFY_TOO_MANY_ATTEMPTS = 3;

    private static final ConcurrentHashMap<String, CaptchaItem> captchaCodeCache = new ConcurrentHashMap<>();
    private static final Map<String, SendRecord> ipSendMap = new HashMap<>();
    private static final Map<String, DayRecord> phoneDayMap = new HashMap<>();

    private static class SendRecord {
        int count;
        long lastAt;

        SendRecord(int count, long lastAt) {
            this.count = count;
            this.lastAt = lastAt;
        }
    }

    private static class DayRecord {
        int count;
        long dayStart;

        DayRecord(int count, long dayStart) {
            this.count = count;
            this.dayStart = dayStart;
        }
    }

    /**
     * 尝试发送验证码：原子完成频控检查 + 计数 + 写缓存（同一类锁，检查与写入之间无竞态）。
     * 调用方在返回 SEND_OK 后再执行实际短信发送。
     *
     * @param ip          可信客户端 IP
     * @param phoneNumber 手机号
     * @param code        SecureRandom 生成的验证码
     * @return SEND_OK 表示已允许并缓存；其余为拒绝原因
     */
    public static synchronized int trySend(String ip, String phoneNumber, String code) {
        long now = System.currentTimeMillis();
        pruneStale(now);
        String ipKey = (ip == null || ip.isEmpty()) ? "unknown" : ip;

        // 同 IP 窗口频控
        SendRecord ipRec = ipSendMap.get(ipKey);
        if (ipRec != null && now - ipRec.lastAt <= IP_WINDOW_MILLIS && ipRec.count >= IP_WINDOW_MAX) {
            return SEND_IP_LIMITED;
        }
        // 同手机号每日上限
        DayRecord dayRec = phoneDayMap.get(phoneNumber);
        if (dayRec != null && now - dayRec.dayStart < DAY_MILLIS && dayRec.count >= PHONE_DAILY_MAX) {
            return SEND_PHONE_DAILY_LIMITED;
        }
        // 同手机号 60 秒重发冷却
        CaptchaItem old = captchaCodeCache.get(phoneNumber);
        if (old != null && old.getExpireTime().isAfter(LocalDateTime.now())) {
            return SEND_COOLDOWN;
        }

        // 计数
        if (ipRec == null || now - ipRec.lastAt > IP_WINDOW_MILLIS) {
            ipRec = new SendRecord(0, now);
            ipSendMap.put(ipKey, ipRec);
        }
        ipRec.count++;
        ipRec.lastAt = now;

        if (dayRec == null || now - dayRec.dayStart >= DAY_MILLIS) {
            dayRec = new DayRecord(0, now);
            phoneDayMap.put(phoneNumber, dayRec);
        }
        dayRec.count++;

        // 写缓存
        CaptchaItem item = new CaptchaItem();
        item.setPhoneNumber(phoneNumber);
        item.setCode(code);
        item.setExpireTime(LocalDateTime.now().plusMinutes(EXPIRE_MINUTES));
        item.setAttempts(0);
        captchaCodeCache.put(phoneNumber, item);
        return SEND_OK;
    }

    /**
     * 校验验证码：失败计数（累计 5 次作废）、成功一次性消费、常量时间比较。
     *
     * @return VERIFY_OK 校验通过（验证码已消费）；其余为失败原因
     */
    public static synchronized int verifyCaptcha(String phoneNumber, String code) {
        CaptchaItem item = captchaCodeCache.get(phoneNumber);
        if (item == null || item.getExpireTime().isBefore(LocalDateTime.now())) {
            captchaCodeCache.remove(phoneNumber);
            return VERIFY_MISSING_OR_EXPIRED;
        }
        if (item.getAttempts() >= MAX_VERIFY_ATTEMPTS) {
            captchaCodeCache.remove(phoneNumber);
            return VERIFY_TOO_MANY_ATTEMPTS;
        }
        boolean matched = code != null && MessageDigest.isEqual(
                item.getCode().getBytes(StandardCharsets.UTF_8),
                code.getBytes(StandardCharsets.UTF_8));
        if (!matched) {
            item.setAttempts(item.getAttempts() + 1);
            if (item.getAttempts() >= MAX_VERIFY_ATTEMPTS) {
                captchaCodeCache.remove(phoneNumber);
                return VERIFY_TOO_MANY_ATTEMPTS;
            }
            return VERIFY_MISMATCH;
        }
        // 一次性消费：校验成功立即移除，防重放
        captchaCodeCache.remove(phoneNumber);
        return VERIFY_OK;
    }

    /**
     * 清理过期记录，防止内存无限增长（阈值触发，避免每次操作全量扫描）。
     */
    private static void pruneStale(long now) {
        if (captchaCodeCache.size() >= 1024) {
            LocalDateTime t = LocalDateTime.now();
            captchaCodeCache.values().removeIf(item -> item.getExpireTime().isBefore(t));
        }
        if (ipSendMap.size() >= 1024) {
            ipSendMap.values().removeIf(rec -> now - rec.lastAt > IP_WINDOW_MILLIS);
        }
        if (phoneDayMap.size() >= 1024) {
            phoneDayMap.values().removeIf(rec -> now - rec.dayStart >= DAY_MILLIS);
        }
    }
}