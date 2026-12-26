package org.linlinjava.litemall.wx.config;

import org.linlinjava.litemall.wx.util.JwtHelper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import javax.annotation.PostConstruct;

/**
 * JWT 签名密钥外置配置。
 * <p>
 * 优先读取 litemall.wx.jwt-secret；未配置时回退环境变量 LITEMALL_WX_JWT_SECRET；
 * 两者均未配置时由 JwtHelper 生成随机密钥（重启失效，仅适合单实例开发环境）。
 * 配置为公开已知的旧密钥或长度不足 32 时启动失败。
 */
@Configuration
public class JwtSecretConfig {

    @Value("${litemall.wx.jwt-secret:${LITEMALL_WX_JWT_SECRET:}}")
    private String jwtSecret;

    @PostConstruct
    public void init() {
        JwtHelper.configure(jwtSecret);
    }
}