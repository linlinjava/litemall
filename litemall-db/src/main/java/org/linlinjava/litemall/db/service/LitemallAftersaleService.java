package org.linlinjava.litemall.db.service;

import org.linlinjava.litemall.db.util.PageUtil;
import org.linlinjava.litemall.db.dao.LitemallAftersaleMapper;
import org.linlinjava.litemall.db.domain.*;
import org.linlinjava.litemall.db.util.AftersaleConstant;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.security.SecureRandom;

@Service
public class LitemallAftersaleService {
    @Resource
    private LitemallAftersaleMapper aftersaleMapper;

    public LitemallAftersale findById(Integer id) {
        return aftersaleMapper.selectByPrimaryKey(id);
    }

    public int countByStatus(Short status) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        example.or().andStatusEqualTo(status).andDeletedEqualTo(false);
        return (int) aftersaleMapper.countByExample(example);
    }

    public LitemallAftersale findById(Integer userId, Integer id) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        example.or().andIdEqualTo(id).andUserIdEqualTo(userId).andDeletedEqualTo(false);
        return aftersaleMapper.selectOneByExample(example);
    }

    public List<LitemallAftersale> queryList(Integer userId, Short status, Integer page, Integer limit, String sort, String order) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        LitemallAftersaleExample.Criteria criteria = example.or();
        criteria.andUserIdEqualTo(userId);
        if (status != null) {
            criteria.andStatusEqualTo(status);
        }
        criteria.andDeletedEqualTo(false);
        if (!StringUtils.isEmpty(sort) && !StringUtils.isEmpty(order)) {
            example.setOrderByClause(sort + " " + order);
        }
        else{
            example.setOrderByClause(LitemallAftersale.Column.addTime.desc());
        }

        PageUtil.startPage(page, limit);
        return aftersaleMapper.selectByExample(example);
    }

    public List<LitemallAftersale> querySelective(Integer orderId, String aftersaleSn, Short status, Integer page, Integer limit, String sort, String order) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        LitemallAftersaleExample.Criteria criteria = example.or();
        if (orderId != null) {
            criteria.andOrderIdEqualTo(orderId);
        }
        if (!StringUtils.isEmpty(aftersaleSn)) {
            criteria.andAftersaleSnEqualTo(aftersaleSn);
        }
        if (status != null) {
            criteria.andStatusEqualTo(status);
        }
        criteria.andDeletedEqualTo(false);
        if (!StringUtils.isEmpty(sort) && !StringUtils.isEmpty(order)) {
            example.setOrderByClause(sort + " " + order);
        }
        else{
            example.setOrderByClause(LitemallAftersale.Column.addTime.desc());
        }

        PageUtil.startPage(page, limit);
        return aftersaleMapper.selectByExample(example);
    }

    /** 售后编号前缀：精确到秒，配合 6 位随机数字保证全局唯一。 */
    private static final DateTimeFormatter AFTERSALE_SN_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final int AFTERSALE_SN_RANDOM_LENGTH = 6;
    private static final int AFTERSALE_SN_MAX_RETRY = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private String getRandomNum(Integer num) {
        String base = "0123456789";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < num; i++) {
            int number = RANDOM.nextInt(base.length());
            sb.append(base.charAt(number));
        }
        return sb.toString();
    }

    /**
     * 售后编号是否已存在：全局判重，且包含逻辑删除记录（与唯一索引 uk_aftersale_sn 的覆盖范围一致）。
     */
    public int countByAftersaleSn(String aftersaleSn) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        example.or().andAftersaleSnEqualTo(aftersaleSn);
        return (int) aftersaleMapper.countByExample(example);
    }

    /**
     * 生成全局唯一售后编号：yyyyMMddHHmmss + 6 位随机数字，共 20 位。
     * 判重范围为全部售后记录而非仅当前用户，连续冲突超过重试上限时抛异常，由唯一索引 uk_aftersale_sn 兜底。
     */
    public String generateAftersaleSn() {
        String prefix = LocalDateTime.now().format(AFTERSALE_SN_TIME_FORMATTER);
        for (int i = 0; i < AFTERSALE_SN_MAX_RETRY; i++) {
            String aftersaleSn = prefix + getRandomNum(AFTERSALE_SN_RANDOM_LENGTH);
            if (countByAftersaleSn(aftersaleSn) == 0) {
                return aftersaleSn;
            }
        }
        throw new IllegalStateException("售后编号生成失败：连续 " + AFTERSALE_SN_MAX_RETRY + " 次与已有售后编号冲突");
    }

    public void add(LitemallAftersale aftersale) {
        aftersale.setAddTime(LocalDateTime.now());
        aftersale.setUpdateTime(LocalDateTime.now());
        aftersaleMapper.insertSelective(aftersale);
    }

    public void deleteByIds(List<Integer> ids) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        example.or().andIdIn(ids).andDeletedEqualTo(false);
        LitemallAftersale aftersale = new LitemallAftersale();
        aftersale.setUpdateTime(LocalDateTime.now());
        aftersale.setDeleted(true);
        aftersaleMapper.updateByExampleSelective(aftersale, example);
    }

    public void deleteById(Integer id) {
        aftersaleMapper.logicalDeleteByPrimaryKey(id);
    }

    public void deleteByOrderId(Integer userId, Integer orderId) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        example.or().andOrderIdEqualTo(orderId).andUserIdEqualTo(userId).andDeletedEqualTo(false);
        LitemallAftersale aftersale = new LitemallAftersale();
        aftersale.setUpdateTime(LocalDateTime.now());
        aftersale.setDeleted(true);
        aftersaleMapper.updateByExampleSelective(aftersale, example);
    }

    public void updateById(LitemallAftersale aftersale) {
        aftersale.setUpdateTime(LocalDateTime.now());
        aftersaleMapper.updateByPrimaryKeySelective(aftersale);
    }

    public LitemallAftersale findByOrderId(Integer userId, Integer orderId) {
        LitemallAftersaleExample example = new LitemallAftersaleExample();
        example.or().andOrderIdEqualTo(orderId).andUserIdEqualTo(userId).andDeletedEqualTo(false);
        return aftersaleMapper.selectOneByExample(example);
    }
}
