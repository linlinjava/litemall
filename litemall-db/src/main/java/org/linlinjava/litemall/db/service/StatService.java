package org.linlinjava.litemall.db.service;

import org.linlinjava.litemall.db.dao.StatMapper;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class StatService {
    @Resource
    private StatMapper statMapper;


    public List<Map> statUser(LocalDateTime start, LocalDateTime end) {
        return statMapper.statUser(start, end);
    }

    public List<Map> statOrder(LocalDateTime start, LocalDateTime end) {
        return statMapper.statOrder(start, end);
    }

    public List<Map> statGoods(LocalDateTime start, LocalDateTime end) {
        return statMapper.statGoods(start, end);
    }
}
