package org.linlinjava.litemall.db.service;

import org.linlinjava.litemall.db.util.PageUtil;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.db.dao.LitemallIpBlacklistMapper;
import org.linlinjava.litemall.db.domain.LitemallIpBlacklist;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * IP黑名单服务
 */
@Service
public class LitemallIpBlacklistService {

    private static final Log logger = LogFactory.getLog(LitemallIpBlacklistService.class);

    /** 类型常量：SQL注入攻击自动封禁 */
    public static final Byte TYPE_SQL_INJECTION = 0;
    /** 类型常量：手动封禁 */
    public static final Byte TYPE_MANUAL = 1;
    /** 状态常量：封禁中 */
    public static final Byte STATUS_BANNED = 0;
    /** 状态常量：已解封 */
    public static final Byte STATUS_RELEASED = 1;

    @Autowired
    private LitemallIpBlacklistMapper ipBlacklistMapper;

    /**
     * 将IP加入黑名单（SQL注入攻击自动封禁），记录URL和参数。
     * 该 IP 已存在生效中的封禁记录时直接返回原记录，避免重复插入。
     *
     * @param ip            IP地址
     * @param reason        原因
     * @param expireMinutes 过期分钟数，null表示永久
     * @param url           请求URL
     * @param params        请求参数
     */
    @Transactional
    public LitemallIpBlacklist addToBlacklist(String ip, String reason, Integer expireMinutes, String url, String params) {
        if (ip == null || ip.isEmpty()) {
            return null;
        }

        LitemallIpBlacklist existing = ipBlacklistMapper.selectBannedByIp(ip);
        if (existing != null) {
            return existing;
        }

        LitemallIpBlacklist record = new LitemallIpBlacklist();
        record.setIp(ip);
        record.setReason(reason);
        record.setType(TYPE_SQL_INJECTION);
        record.setStatus(STATUS_BANNED);
        record.setUrl(url);
        record.setParams(params);
        record.setAddTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        record.setDeleted(false);

        if (expireMinutes != null && expireMinutes > 0) {
            record.setExpireTime(LocalDateTime.now().plusMinutes(expireMinutes));
        }

        try {
            ipBlacklistMapper.insert(record);
            logger.warn("IP已被加入黑名单: " + ip + ", 原因: " + reason);
            return record;
        } catch (Exception e) {
            logger.error("添加IP到黑名单失败: " + ip, e);
            return null;
        }
    }

    /**
     * 移除IP出黑名单（逻辑删除该IP全部生效记录）
     */
    @Transactional
    public boolean removeFromBlacklist(String ip) {
        if (ip == null || ip.isEmpty()) {
            return false;
        }
        return ipBlacklistMapper.logicalDeleteByIp(ip) > 0;
    }

    /**
     * 分页查询黑名单列表
     */
    public List<LitemallIpBlacklist> querySelective(String ip, Byte type, Byte status, Integer page, Integer limit, String sort, String order) {
        PageUtil.startPage(page, limit);
        return ipBlacklistMapper.selectSelective(ip, type, status, sort, order);
    }

    public LitemallIpBlacklist findById(Integer id) {
        return ipBlacklistMapper.selectByPrimaryKey(id);
    }

    /**
     * 手动添加IP到黑名单
     */
    @Transactional
    public LitemallIpBlacklist addManual(String ip, String reason, Integer expireMinutes) {
        if (ip == null || ip.isEmpty()) {
            return null;
        }

        LitemallIpBlacklist record = new LitemallIpBlacklist();
        record.setIp(ip);
        record.setReason(reason);
        record.setType(TYPE_MANUAL);
        record.setStatus(STATUS_BANNED);
        record.setAddTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        record.setDeleted(false);

        if (expireMinutes != null && expireMinutes > 0) {
            record.setExpireTime(LocalDateTime.now().plusMinutes(expireMinutes));
        }

        ipBlacklistMapper.insert(record);
        logger.warn("手动添加IP到黑名单: " + ip + ", 原因: " + reason);
        return record;
    }

    /**
     * 根据ID删除（逻辑删除）
     */
    @Transactional
    public boolean deleteById(Integer id) {
        return ipBlacklistMapper.logicalDeleteByPrimaryKey(id) > 0;
    }

    /**
     * 根据ID更新过期时间（null 表示永久）
     */
    @Transactional
    public boolean updateExpireTime(Integer id, LocalDateTime expireTime) {
        return ipBlacklistMapper.updateExpireTimeById(id, expireTime) > 0;
    }

    /**
     * 根据ID更新状态为已解封
     */
    @Transactional
    public boolean updateStatusReleased(Integer id) {
        LitemallIpBlacklist record = new LitemallIpBlacklist();
        record.setId(id);
        record.setStatus(STATUS_RELEASED);
        record.setUpdateTime(LocalDateTime.now());
        return ipBlacklistMapper.updateByPrimaryKeySelective(record) > 0;
    }

    /**
     * 全部生效中的黑名单（启动加载用）
     */
    public List<LitemallIpBlacklist> queryAllBanned() {
        return ipBlacklistMapper.selectAllBanned();
    }
}