package org.linlinjava.litemall.db;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallAftersaleMapper;
import org.linlinjava.litemall.db.dao.LitemallOrderMapper;
import org.linlinjava.litemall.db.domain.LitemallAftersale;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 订单号/售后编号唯一约束验证：建表脚本中的 uk_order_sn / uk_aftersale_sn 生效，
 * 重复编号在数据库层被拒绝。
 */
@H2SpringBootTest
public class OrderSnUniqueConstraintTest {

    @Autowired
    private LitemallOrderMapper orderMapper;
    @Autowired
    private LitemallAftersaleMapper aftersaleMapper;

    private LitemallOrder order(String orderSn) {
        LitemallOrder order = new LitemallOrder();
        order.setUserId(1);
        order.setOrderSn(orderSn);
        order.setOrderStatus((short) 101);
        order.setConsignee("测试");
        order.setMobile("13800000000");
        order.setAddress("测试地址");
        order.setGoodsPrice(new BigDecimal("10.00"));
        order.setFreightPrice(BigDecimal.ZERO);
        order.setCouponPrice(BigDecimal.ZERO);
        order.setIntegralPrice(BigDecimal.ZERO);
        order.setGrouponPrice(BigDecimal.ZERO);
        order.setOrderPrice(new BigDecimal("10.00"));
        order.setActualPrice(new BigDecimal("10.00"));
        return order;
    }

    private LitemallAftersale aftersale(String aftersaleSn) {
        LitemallAftersale aftersale = new LitemallAftersale();
        aftersale.setAftersaleSn(aftersaleSn);
        aftersale.setOrderId(1);
        aftersale.setUserId(1);
        return aftersale;
    }

    @Test
    public void duplicateOrderSnIsRejectedByUniqueIndex() {
        String orderSn = "20261230210000123456";
        orderMapper.insertSelective(order(orderSn));

        assertThrows(DataAccessException.class, () -> orderMapper.insertSelective(order(orderSn)));
    }

    @Test
    public void duplicateAftersaleSnIsRejectedByUniqueIndex() {
        String aftersaleSn = "20261230210000654321";
        aftersaleMapper.insertSelective(aftersale(aftersaleSn));

        assertThrows(DataAccessException.class, () -> aftersaleMapper.insertSelective(aftersale(aftersaleSn)));
    }
}
