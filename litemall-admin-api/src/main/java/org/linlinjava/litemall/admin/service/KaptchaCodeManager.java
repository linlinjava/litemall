package org.linlinjava.litemall.admin.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 管理后台图形验证码缓存。
 * <p>
 * 验证码不存储在 HttpSession 中，而是以 captchaKey 为键保存在服务端本地缓存，
 * 前端获取验证码时拿到 captchaKey，登录时随请求体回传，由服务端直接按 key 查找。
 * 因此前后端跨域名部署（浏览器不携带同源 Cookie）时也能正常校验。
 * <p>
 * 安全机制：
 * <ul>
 *   <li>验证码有效期 60 秒；</li>
 *   <li>校验即消费：无论成功失败均立即移除，防止同一验证码被反复尝试；</li>
 *   <li>忽略大小写比较并使用常量时间比较，避免时间侧信道；</li>
 *   <li>过期记录清理与容量上限，防止内存无限增长。</li>
 * </ul>
 * 注意：内存态缓存适用于单实例部署；多实例部署需替换为 Redis 等共享存储。
 */
public class KaptchaCodeManager {

    /** 验证码有效期（毫秒）：60 秒 */
    private static final long EXPIRE_MILLIS = 60 * 1000L;
    /** 缓存容量阈值，达到后进行过期清理/淘汰 */
    private static final int MAX_CACHE_SIZE = 1024;

    private static final ConcurrentHashMap<String, KaptchaItem> KAPTCHA_CACHE = new ConcurrentHashMap<>();

    private static class KaptchaItem {
        final String text;
        final long expireAt;

        KaptchaItem(String text, long expireAt) {
            this.text = text;
            this.expireAt = expireAt;
        }
    }

    /**
     * 保存验证码文本并返回 captchaKey。
     */
    public static String put(String text) {
        return put(text, EXPIRE_MILLIS);
    }

    /**
     * 保存验证码文本并返回 captchaKey（可指定有效期，供测试使用）。
     *
     * @param text       验证码文本
     * @param ttlMillis  有效期（毫秒）
     * @return 前端登录时需回传的 captchaKey
     */
    static synchronized String put(String text, long ttlMillis) {
        long now = System.currentTimeMillis();
        pruneStale(now);
        String captchaKey = UUID.randomUUID().toString();
        KAPTCHA_CACHE.put(captchaKey, new KaptchaItem(text, now + ttlMillis));
        return captchaKey;
    }

    /**
     * 校验验证码（忽略大小写）。
     * 校验即消费：只要 key 存在，无论校验是否通过都会立即移除，防止重复尝试。
     *
     * @param captchaKey 获取验证码时返回的 captchaKey
     * @param code       用户输入的验证码
     * @return true 表示验证通过且已消费
     */
    public static boolean verify(String captchaKey, String code) {
        if (captchaKey == null || captchaKey.isEmpty() || code == null || code.isEmpty()) {
            return false;
        }
        KaptchaItem item = KAPTCHA_CACHE.remove(captchaKey);
        if (item == null || System.currentTimeMillis() > item.expireAt) {
            return false;
        }
        byte[] input = code.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        byte[] expected = item.text.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(input, expected);
    }

    /**
     * 清理过期记录，防止内存无限增长。
     */
    private static void pruneStale(long now) {
        if (KAPTCHA_CACHE.size() < MAX_CACHE_SIZE) {
            return;
        }
        KAPTCHA_CACHE.entrySet().removeIf(entry -> entry.getValue().expireAt < now);
        if (KAPTCHA_CACHE.size() >= MAX_CACHE_SIZE) {
            Iterator<String> it = KAPTCHA_CACHE.keySet().iterator();
            if (it.hasNext()) {
                KAPTCHA_CACHE.remove(it.next());
            }
        }
    }
}
