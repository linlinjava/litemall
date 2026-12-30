package org.linlinjava.litemall.db.service;

import org.linlinjava.litemall.db.util.PageUtil;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.db.dao.LitemallWeakPasswordMapper;
import org.linlinjava.litemall.db.domain.LitemallWeakPassword;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 弱口令字典服务
 */
@Service
public class LitemallWeakPasswordService {

    private static final Log logger = LogFactory.getLog(LitemallWeakPasswordService.class);

    @Autowired
    private LitemallWeakPasswordMapper weakPasswordMapper;

    public List<LitemallWeakPassword> querySelective(String password, Integer page, Integer limit, String sort, String order) {
        if (!StringUtils.isEmpty(sort) && !StringUtils.isEmpty(order)) {
            PageUtil.startPage(page, limit);
            return weakPasswordMapper.selectSelective(password, sort, order);
        }
        PageUtil.startPage(page, limit);
        return weakPasswordMapper.selectSelective(password, null, null);
    }

    public boolean existsByPassword(String password) {
        if (StringUtils.isEmpty(password)) {
            return false;
        }
        return weakPasswordMapper.countByPassword(password) > 0;
    }

    public void add(LitemallWeakPassword weakPassword) {
        weakPassword.setAddTime(LocalDateTime.now());
        weakPassword.setUpdateTime(LocalDateTime.now());
        weakPassword.setDeleted(false);
        weakPasswordMapper.insertSelective(weakPassword);
    }

    public LitemallWeakPassword findById(Integer id) {
        return weakPasswordMapper.selectByPrimaryKey(id);
    }

    public int updateById(LitemallWeakPassword weakPassword) {
        weakPassword.setUpdateTime(LocalDateTime.now());
        return weakPasswordMapper.updateByPrimaryKeySelective(weakPassword);
    }

    public void deleteById(Integer id) {
        weakPasswordMapper.logicalDeleteByPrimaryKey(id);
    }

    /**
     * 判断密码是否命中弱口令字典。
     * <p>字典表缺失等异常情况下记录错误日志并返回 false（可用性优先，
     * 不阻断登录/注册主流程）；部署时务必执行弱口令字典初始化 SQL。</p>
     */
    public boolean isWeakPassword(String password) {
        if (StringUtils.isEmpty(password)) {
            return false;
        }
        try {
            return weakPasswordMapper.countByPassword(password) > 0;
        } catch (Exception e) {
            logger.error("弱口令字典查询失败，请确认已执行 litemall_weak_password 建表与字典初始化 SQL", e);
            return false;
        }
    }
}