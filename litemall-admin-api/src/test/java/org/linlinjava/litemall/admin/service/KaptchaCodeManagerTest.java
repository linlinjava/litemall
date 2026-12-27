package org.linlinjava.litemall.admin.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理后台图形验证码缓存单元测试：
 * 不依赖 HttpSession，按 captchaKey 从本地缓存校验；
 * 忽略大小写、一次性消费、过期失效。
 */
public class KaptchaCodeManagerTest {

    @Test
    public void verifySucceedsCaseInsensitiveAndConsumes() {
        String key = KaptchaCodeManager.put("AB12");

        assertTrue(KaptchaCodeManager.verify(key, "ab12"));
        // 校验通过后立即消费，不能重复使用
        assertFalse(KaptchaCodeManager.verify(key, "AB12"));
    }

    @Test
    public void wrongCodeFailsAndConsumes() {
        String key = KaptchaCodeManager.put("AB12");

        assertFalse(KaptchaCodeManager.verify(key, "0000"));
        // 校验失败同样作废，防止同一验证码被反复尝试
        assertFalse(KaptchaCodeManager.verify(key, "AB12"));
    }

    @Test
    public void expiredCodeFails() {
        String key = KaptchaCodeManager.put("AB12", -1L);

        assertFalse(KaptchaCodeManager.verify(key, "AB12"));
    }

    @Test
    public void missingKeyOrCodeFails() {
        String key = KaptchaCodeManager.put("AB12");

        assertFalse(KaptchaCodeManager.verify(null, "AB12"));
        assertFalse(KaptchaCodeManager.verify(key, null));
        assertFalse(KaptchaCodeManager.verify(key, ""));
        assertFalse(KaptchaCodeManager.verify("not-exists", "AB12"));
    }
}
