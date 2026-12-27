package org.linlinjava.litemall.admin.web;

import com.google.code.kaptcha.Producer;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.admin.service.KaptchaCodeManager;
import org.springframework.test.util.ReflectionTestUtils;

import java.awt.image.BufferedImage;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 后台登录验证码接口单元测试：
 * 生成验证码不依赖 HttpSession，返回 captchaKey 与图片，登录时可凭 captchaKey 校验。
 */
public class AdminAuthControllerKaptchaTest {

    @Test
    @SuppressWarnings("unchecked")
    public void kaptchaReturnsKeyAndCanBeVerifiedWithoutSession() {
        AdminAuthController controller = new AdminAuthController();
        Producer producer = new Producer() {
            @Override
            public String createText() {
                return "AB12";
            }

            @Override
            public BufferedImage createImage(String text) {
                return new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
            }
        };
        ReflectionTestUtils.setField(controller, "kaptchaProducer", producer);

        Map<String, Object> response = (Map<String, Object>) controller.kaptcha();
        assertEquals(0, response.get("errno"));

        Map<String, Object> data = (Map<String, Object>) response.get("data");
        String captchaKey = (String) data.get("captchaKey");
        assertNotNull(captchaKey);
        String captchaImg = (String) data.get("captchaImg");
        assertNotNull(captchaImg);
        assertTrue(captchaImg.startsWith("data:image/jpeg;base64,"));

        // 与 session 无关，凭返回的 captchaKey 即可校验
        assertTrue(KaptchaCodeManager.verify(captchaKey, "ab12"));
    }
}
