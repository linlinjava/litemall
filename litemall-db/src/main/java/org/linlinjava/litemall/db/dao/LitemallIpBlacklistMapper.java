package org.linlinjava.litemall.db.dao;

import org.apache.ibatis.annotations.Param;
import org.linlinjava.litemall.db.domain.LitemallIpBlacklist;

import java.time.LocalDateTime;
import java.util.List;

/**
 * IP黑名单 Mapper（手写精简版，仅覆盖业务所需语句）
 */
public interface LitemallIpBlacklistMapper {

    int insert(LitemallIpBlacklist record);

    LitemallIpBlacklist selectByPrimaryKey(Integer id);

    int updateByPrimaryKeySelective(LitemallIpBlacklist record);

    int logicalDeleteByPrimaryKey(Integer id);

    int logicalDeleteByIp(@Param("ip") String ip);

    /**
     * 显式更新过期时间（允许置 NULL 表示永久封禁）
     */
    int updateExpireTimeById(@Param("id") Integer id, @Param("expireTime") LocalDateTime expireTime);

    /**
     * 查询某 IP 当前生效（未删除且封禁中）的记录
     */
    LitemallIpBlacklist selectBannedByIp(@Param("ip") String ip);

    /**
     * 条件查询（sort/order 由控制器 @Sort/@Order 白名单校验后传入）
     */
    List<LitemallIpBlacklist> selectSelective(@Param("ip") String ip,
                                              @Param("type") Byte type,
                                              @Param("status") Byte status,
                                              @Param("sort") String sort,
                                              @Param("order") String order);

    /**
     * 全部生效中的黑名单（启动加载用）
     */
    List<LitemallIpBlacklist> selectAllBanned();
}