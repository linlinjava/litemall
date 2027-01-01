package org.linlinjava.litemall.admin.config;

import com.google.code.kaptcha.Producer;
import com.google.code.kaptcha.impl.DefaultKaptcha;
import com.google.code.kaptcha.util.Config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Properties;

@Configuration
public class KaptchaConfig {

    @Bean
    public Producer kaptchaProducer() {
        Properties properties = new Properties();
        // 图片尺寸：加宽加高，提升显示效果
        properties.setProperty("kaptcha.image.width", "140");
        properties.setProperty("kaptcha.image.height", "50");
        // 边框：细微边框，视觉更清晰
        properties.setProperty("kaptcha.border", "yes");
        properties.setProperty("kaptcha.border.color", "200,200,200");
        properties.setProperty("kaptcha.border.thickness", "1");
        // 字体配置
        properties.setProperty("kaptcha.textproducer.font.size", "36");
        properties.setProperty("kaptcha.textproducer.font.color", "black");
        properties.setProperty("kaptcha.textproducer.font.names", "Arial,Courier");
        // 文本生成器：使用 SecureRandom 替代 kaptcha 默认的 Random（CVE-2018-18531）
        properties.setProperty("kaptcha.textproducer.impl", SecureRandomTextProducer.class.getName());
        // 字符集：去除易混淆字符 0/O, 1/I/L/l
        properties.setProperty("kaptcha.textproducer.char.string", "23456789ABCDEFGHJKMNPQRSTUVWXYZ");
        properties.setProperty("kaptcha.textproducer.char.length", "4");
        // 字符间距
        properties.setProperty("kaptcha.textproducer.char.space", "4");
        // 噪点：使用默认噪点实现，增加安全性
        properties.setProperty("kaptcha.noise.impl", "com.google.code.kaptcha.impl.DefaultNoise");
        properties.setProperty("kaptcha.noise.color", "100,100,100");
        // 背景渐变：从浅色到白色，略有层次感
        properties.setProperty("kaptcha.background.clear.from", "245,245,245");
        properties.setProperty("kaptcha.background.clear.to", "white");
        // 图片渲染效果：添加水波纹，增加识别难度
        properties.setProperty("kaptcha.obscurificator.impl", "com.google.code.kaptcha.impl.WaterRipple");

        DefaultKaptcha kaptcha = new DefaultKaptcha();
        Config config = new Config(properties);
        kaptcha.setConfig(config);
        return kaptcha;
    }

}