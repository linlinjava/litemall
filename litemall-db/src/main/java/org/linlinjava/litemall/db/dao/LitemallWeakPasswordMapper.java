package org.linlinjava.litemall.db.dao;

import org.apache.ibatis.annotations.Param;
import org.linlinjava.litemall.db.domain.LitemallWeakPassword;

import java.util.List;

/**
 * 弱口令字典 Mapper（手写精简版，仅覆盖业务所需语句）
 */
public interface LitemallWeakPasswordMapper {

    int insertSelective(LitemallWeakPassword record);

    LitemallWeakPassword selectByPrimaryKey(Integer id);

    int updateByPrimaryKeySelective(LitemallWeakPassword record);

    int logicalDeleteByPrimaryKey(Integer id);

    long countByPassword(@Param("password") String password);

    /**
     * 条件查询（sort/order 由控制器 @Sort/@Order 白名单校验后传入）
     */
    List<LitemallWeakPassword> selectSelective(@Param("password") String password,
                                               @Param("sort") String sort,
                                               @Param("order") String order);
}