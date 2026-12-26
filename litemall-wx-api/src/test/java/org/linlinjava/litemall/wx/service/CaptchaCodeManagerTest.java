package org.linlinjava.litemall.wx.service;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.wx.dto.CaptchaItem;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 短信验证码频控与校验单元测试：
 * 一次性消费、失败计数作废、重发冷却、IP/手机号频控、过期失效。
 * 缓存为静态内存态，各用例使用唯一手机号/IP 隔离。
 */
public class CaptchaCodeManagerTest {

    private static String uniquePhone() {
        return "138" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String uniqueIp() {
        return "10.77." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250)
                + "-" + UUID.randomUUID().toString().substring(0, 4);
    }

    @SuppressWarnings("unchecked")
    private static ConcurrentHashMap<String, CaptchaItem> cache() throws Exception {
        Field f = CaptchaCodeManager.class.getDeclaredField("captchaCodeCache");
        f.setAccessible(true);
        return (ConcurrentHashMap<String, CaptchaItem>) f.get(null);
    }

    @Test
    public void verifySuccessConsumesCode() {
        String phone = uniquePhone();
        assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(uniqueIp(), phone, "123456"));
        assertEquals(CaptchaCodeManager.VERIFY_OK, CaptchaCodeManager.verifyCaptcha(phone, "123456"));
        // 一次性消费：有效期内重放必须失败
        assertEquals(CaptchaCodeManager.VERIFY_MISSING_OR_EXPIRED, CaptchaCodeManager.verifyCaptcha(phone, "123456"));
    }

    @Test
    public void resendWithinValidityIsCoolingDown() {
        String phone = uniquePhone();
        String ip = uniqueIp();
        assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(ip, phone, "111111"));
        assertEquals(CaptchaCodeManager.SEND_COOLDOWN, CaptchaCodeManager.trySend(ip, phone, "222222"));
    }

    @Test
    public void fiveWrongAttemptsInvalidateCode() {
        String phone = uniquePhone();
        assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(uniqueIp(), phone, "654321"));
        for (int i = 0; i < 4; i++) {
            assertEquals(CaptchaCodeManager.VERIFY_MISMATCH, CaptchaCodeManager.verifyCaptcha(phone, "000000"));
        }
        // 第 5 次失败即作废
        assertEquals(CaptchaCodeManager.VERIFY_TOO_MANY_ATTEMPTS, CaptchaCodeManager.verifyCaptcha(phone, "000000"));
        // 作废后即使输入正确验证码也不再通过
        assertEquals(CaptchaCodeManager.VERIFY_MISSING_OR_EXPIRED, CaptchaCodeManager.verifyCaptcha(phone, "654321"));
    }

    @Test
    public void nullCodeIsMismatch() {
        String phone = uniquePhone();
        assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(uniqueIp(), phone, "123123"));
        assertEquals(CaptchaCodeManager.VERIFY_MISMATCH, CaptchaCodeManager.verifyCaptcha(phone, null));
    }

    @Test
    public void verifyUnknownPhoneIsMissing() {
        assertEquals(CaptchaCodeManager.VERIFY_MISSING_OR_EXPIRED,
                CaptchaCodeManager.verifyCaptcha(uniquePhone(), "123456"));
    }

    @Test
    public void ipWindowLimit() {
        String ip = uniqueIp();
        for (int i = 0; i < 5; i++) {
            assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(ip, uniquePhone(), "123456"));
        }
        assertEquals(CaptchaCodeManager.SEND_IP_LIMITED, CaptchaCodeManager.trySend(ip, uniquePhone(), "123456"));
    }

    @Test
    public void phoneDailyLimit() {
        String phone = uniquePhone();
        // 每次校验成功消费验证码以避开重发冷却；每次换 IP 避开 IP 频控
        for (int i = 0; i < 10; i++) {
            assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(uniqueIp(), phone, "123456"));
            assertEquals(CaptchaCodeManager.VERIFY_OK, CaptchaCodeManager.verifyCaptcha(phone, "123456"));
        }
        assertEquals(CaptchaCodeManager.SEND_PHONE_DAILY_LIMITED,
                CaptchaCodeManager.trySend(uniqueIp(), phone, "123456"));
    }

    @Test
    public void expiredCodeIsRejectedAndResendAllowed() throws Exception {
        String phone = uniquePhone();
        String ip = uniqueIp();
        assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(ip, phone, "999999"));
        // 将缓存中的过期时间拨回过去，模拟有效期结束
        cache().get(phone).setExpireTime(LocalDateTime.now().minusMinutes(2));
        assertEquals(CaptchaCodeManager.VERIFY_MISSING_OR_EXPIRED, CaptchaCodeManager.verifyCaptcha(phone, "999999"));
        assertEquals(CaptchaCodeManager.SEND_OK, CaptchaCodeManager.trySend(ip, phone, "888888"));
    }
}