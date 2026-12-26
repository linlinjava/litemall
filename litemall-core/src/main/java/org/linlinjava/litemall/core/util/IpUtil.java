package org.linlinjava.litemall.core.util;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import javax.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * IP地址相关工具类
 */
public class IpUtil {

    private static final Log logger = LogFactory.getLog(IpUtil.class);

    /**
     * 可信反向代理规则列表（精确 IP 或 IPv4 CIDR）。
     * 由 SecurityIpConfig 启动时从配置 litemall.security.trusted-proxies 注入；
     * 默认仅信任本机回环，不做"整个私网段默认可信"的宽松假设。
     */
    private static volatile List<String> trustedProxyRules = Arrays.asList("127.0.0.1", "::1");

    /**
     * 设置可信代理规则列表（供 SecurityIpConfig 注入，也可测试中直接调用）。
     */
    public static void setTrustedProxies(List<String> rules) {
        if (rules == null) {
            trustedProxyRules = Collections.emptyList();
        } else {
            trustedProxyRules = new CopyOnWriteArrayList<>(rules);
        }
    }

    public static String getIpAddr(HttpServletRequest request) {
        String ipAddress;
        try {
            ipAddress = request.getHeader("x-forwarded-for");
            if (ipAddress == null || ipAddress.length() == 0 || "unknown".equalsIgnoreCase(ipAddress)) {
                ipAddress = request.getHeader("Proxy-Client-IP");
            }
            if (ipAddress == null || ipAddress.length() == 0 || "unknown".equalsIgnoreCase(ipAddress)) {
                ipAddress = request.getHeader("WL-Proxy-Client-IP");
            }
            if (ipAddress == null || ipAddress.length() == 0 || "unknown".equalsIgnoreCase(ipAddress)) {
                ipAddress = request.getRemoteAddr();
                if (ipAddress.equals("127.0.0.1")) {
                    // 根据网卡取本机配置的IP
                    InetAddress inet = null;
                    try {
                        inet = InetAddress.getLocalHost();
                    } catch (UnknownHostException e) {
                        logger.error(e.getMessage(), e);
                    }
                    ipAddress = inet.getHostAddress();
                }
            }
            // 多级代理场景 X-Forwarded-For 形如 "客户端, 代理1, 代理2"：
            // 最左侧值由客户端注入、可伪造，取最右侧（离本机最近一跳所见的地址）
            if (ipAddress != null && ipAddress.indexOf(",") > 0) {
                String[] hops = ipAddress.split(",");
                ipAddress = hops[hops.length - 1].trim();
            }
        } catch (Exception e) {
            ipAddress = "";
        }

        return ipAddress;
    }

    /**
     * 获取用于安全限流等场景的客户端 IP（防伪造）。
     * <ul>
     *   <li>TCP 直连地址不在可信代理列表内：忽略所有代理头，直接返回直连地址；</li>
     *   <li>TCP 直连地址可信：从 X-Forwarded-For 最右向左回溯，跳过仍属可信
     *       代理的跳，取第一个不可信值即客户端真实 IP（客户端伪造的假 IP
     *       位于最左侧，永远轮不到被采信）；</li>
     *   <li>整条链路均可信或无 XFF：返回直连地址。</li>
     * </ul>
     * 可信代理列表由 litemall.security.trusted-proxies 显式配置
     * （精确 IP 或 IPv4 CIDR），直连公网部署应配置为空。
     */
    public static String getTrustedClientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isEmpty() || !isTrustedProxy(remoteAddr)) {
            return remoteAddr == null ? "" : remoteAddr;
        }
        String xff = request.getHeader("x-forwarded-for");
        if (xff == null || xff.trim().isEmpty()) {
            return remoteAddr;
        }
        String[] hops = xff.split(",");
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = normalizeHop(hops[i]);
            if (hop.isEmpty() || "unknown".equalsIgnoreCase(hop)) {
                continue;
            }
            if (isTrustedProxy(hop)) {
                // 该跳仍是可信代理，继续向左回溯
                continue;
            }
            return hop;
        }
        // 整条链路均为可信代理（如代理自探测请求），取最左侧非空值兜底
        for (String h : hops) {
            String hop = normalizeHop(h);
            if (!hop.isEmpty() && !"unknown".equalsIgnoreCase(hop)) {
                return hop;
            }
        }
        return remoteAddr;
    }

    /**
     * 判断地址是否命中可信代理列表（精确 IP 或 IPv4 CIDR）。
     */
    public static boolean isTrustedProxy(String ip) {
        if (ip == null || ip.isEmpty()) {
            return false;
        }
        String v = ip.trim();
        for (String rule : trustedProxyRules) {
            String r = rule == null ? "" : rule.trim();
            if (r.isEmpty()) {
                continue;
            }
            if (r.equals(v)) {
                return true;
            }
            if (r.contains("/") && matchesCidr(v, r)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 清洗 XFF 单跳值：去除首尾空白、IPv6 方括号与 IPv4 端口后缀。
     */
    private static String normalizeHop(String hop) {
        if (hop == null) {
            return "";
        }
        String v = hop.trim();
        if (v.startsWith("[") && v.endsWith("]") && v.length() > 2) {
            v = v.substring(1, v.length() - 1);
        }
        // 仅清洗 "IPv4:端口" 形式，避免破坏 IPv6 冒号
        if (v.matches("[0-9.]+:\\d+")) {
            v = v.substring(0, v.indexOf(':'));
        }
        return v;
    }

    /**
     * IPv4 CIDR 匹配（如 10.0.0.0/24）。
     */
    private static boolean matchesCidr(String ip, String cidr) {
        try {
            String[] parts = cidr.split("/");
            if (parts.length != 2) {
                return false;
            }
            long ruleIp = ipv4ToLong(parts[0].trim());
            int prefix = Integer.parseInt(parts[1].trim());
            if (ruleIp < 0 || prefix < 0 || prefix > 32) {
                return false;
            }
            long ipVal = ipv4ToLong(ip);
            if (ipVal < 0) {
                return false;
            }
            long mask = prefix == 0 ? 0L : (-1L << (32 - prefix)) & 0xFFFFFFFFL;
            return (ipVal & mask) == (ruleIp & mask);
        } catch (Exception e) {
            return false;
        }
    }

    private static long ipv4ToLong(String ip) {
        String[] octets = ip.split("\\.");
        if (octets.length != 4) {
            return -1;
        }
        long val = 0;
        for (String o : octets) {
            int n = Integer.parseInt(o);
            if (n < 0 || n > 255) {
                return -1;
            }
            val = (val << 8) | n;
        }
        return val;
    }
}