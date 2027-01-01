package org.linlinjava.litemall.admin.config;

import com.google.code.kaptcha.text.TextProducer;
import com.google.code.kaptcha.util.Config;
import com.google.code.kaptcha.util.Configurable;

import java.security.SecureRandom;

/**
 * 使用 SecureRandom 生成验证码文本，替代 kaptcha 2.3.2 的 DefaultTextCreator
 * （其内部使用 java.util.Random，存在 CVE-2018-18531 验证码可预测问题）。
 * <p>
 * 由 kaptcha 的 Config 通过无参构造实例化并回调 {@link #setConfig(Config)}，
 * 字符集与长度沿用 kaptcha.textproducer.char.string / char.length 配置。
 */
public class SecureRandomTextProducer extends Configurable implements TextProducer {

    private static final SecureRandom RANDOM = new SecureRandom();

    private char[] chars = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();
    private int length = 4;

    @Override
    public void setConfig(Config config) {
        super.setConfig(config);
        char[] configuredChars = config.getTextProducerCharString();
        if (configuredChars != null && configuredChars.length > 0) {
            this.chars = configuredChars;
        }
        this.length = Math.max(1, config.getTextProducerCharLength());
    }

    @Override
    public String getText() {
        StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            text.append(chars[RANDOM.nextInt(chars.length)]);
        }
        return text.toString();
    }
}
