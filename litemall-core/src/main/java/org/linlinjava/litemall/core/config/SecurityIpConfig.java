package org.linlinjava.litemall.core.config;

import org.linlinjava.litemall.core.util.IpUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;

/**
 * 安全相关 IP 配置：注入可信反向代理地址列表。
 * <p>仅当 TCP 直连地址命中该列表时，登录限流等安全逻辑才信任
 * X-Forwarded-For；配置为空则不信任任何代理头（直连公网部署推荐）。</p>
 */
@Component
public class SecurityIpConfig {

    /**
     * 可信代理列表，逗号分隔，支持精确 IP 与 IPv4 CIDR（如 10.0.0.0/24）。
     * 默认仅本机回环（nginx 与应用同机部署的常见形态）。
     */
    @Value("${litemall.security.trusted-proxies:127.0.0.1,::1}")
    private String trustedProxies;

    @PostConstruct
    public void init() {
        List<String> rules = new ArrayList<>();
        if (trustedProxies != null) {
            for (String rule : trustedProxies.split(",")) {
                String r = rule.trim();
                if (!r.isEmpty()) {
                    rules.add(r);
                }
            }
        }
        IpUtil.setTrustedProxies(rules);
    }
}