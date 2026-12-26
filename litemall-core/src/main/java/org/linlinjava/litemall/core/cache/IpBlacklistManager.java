package org.linlinjava.litemall.core.cache;

import org.linlinjava.litemall.db.domain.LitemallIpBlacklist;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * IP黑名单内存缓存（启动时从数据库加载，管理端操作时同步更新）。
 * 使用 ConcurrentHashMap 保证并发安全（原 etm 实现为 HashMap，存在并发风险）。
 */
public class IpBlacklistManager {
    private static final Map<String, LitemallIpBlacklist> IP_BLACKLIST = new ConcurrentHashMap<>();

    public static void add(String ip, LitemallIpBlacklist ipBlacklist) {
        if (ip == null || ipBlacklist == null) {
            return;
        }
        IP_BLACKLIST.put(ip, ipBlacklist);
    }

    public static void rm(String ip) {
        if (ip == null) {
            return;
        }
        IP_BLACKLIST.remove(ip);
    }

    public static boolean contains(String ip) {
        return ip != null && IP_BLACKLIST.containsKey(ip);
    }

    public static LitemallIpBlacklist get(String clientIp) {
        if (clientIp == null) {
            return null;
        }
        return IP_BLACKLIST.get(clientIp);
    }
}