package org.linlinjava.litemall.db.dao;

import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface StatMapper {
    List<Map> statUser(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    List<Map> statOrder(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    List<Map> statGoods(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}