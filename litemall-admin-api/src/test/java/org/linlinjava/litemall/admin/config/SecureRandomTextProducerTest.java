package org.linlinjava.litemall.admin.config;

import com.google.code.kaptcha.Producer;
import com.google.code.kaptcha.util.Config;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证码文本生成器安全修复（CVE-2018-18531）回归测试。
 */
public class SecureRandomTextProducerTest {

    @Test
    public void configuredProducerUsesSecureRandomTextProducer() {
        Producer producer = new KaptchaConfig().kaptchaProducer();
        Set<String> generated = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            String text = producer.createText();
            assertEquals(4, text.length());
            for (int j = 0; j < text.length(); j++) {
                assertTrue("23456789ABCDEFGHJKMNPQRSTUVWXYZ".indexOf(text.charAt(j)) >= 0,
                        "验证码字符应在配置的字符集内: " + text);
            }
            generated.add(text);
        }
        assertTrue(generated.size() > 1, "验证码不应固定不变");
    }

    @Test
    public void customConfigControlsCharsetAndLength() {
        Properties properties = new Properties();
        properties.setProperty("kaptcha.textproducer.char.string", "0123456789");
        properties.setProperty("kaptcha.textproducer.char.length", "6");

        SecureRandomTextProducer producer = new SecureRandomTextProducer();
        producer.setConfig(new Config(properties));
        String text = producer.getText();
        assertEquals(6, text.length());
        for (int i = 0; i < text.length(); i++) {
            assertTrue(text.charAt(i) >= '0' && text.charAt(i) <= '9',
                    "验证码字符应在自定义字符集内: " + text);
        }
    }
}
