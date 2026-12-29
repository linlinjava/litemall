package org.linlinjava.litemall.db.service;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallOrderGoodsMapper;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.domain.OrderVo;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 管理端订单列表查询（queryVoSelective）的筛选与安全回归测试：
 * 1. 查询条件全部参数化绑定，模糊查询输入中的引号等元字符不会被当作 SQL 执行；
 * 2. 用户 ID / 手机号 / 支付交易号筛选与管理员备注可正常读写。
 */
@H2SpringBootTest
public class LitemallOrderQueryVoTest {

    @Autowired
    private LitemallOrderService orderService;
    @Autowired
    private LitemallOrderGoodsMapper orderGoodsMapper;

    private LitemallOrder insertOrder(String orderSn, int userId, String mobile, String payId, String adminRemark) {
        LitemallOrder order = new LitemallOrder();
        order.setUserId(userId);
        order.setOrderSn(orderSn);
        order.setOrderStatus((short) 201);
        order.setConsignee("查询测试收货人");
        order.setMobile(mobile);
        order.setAddress("查询测试地址");
        order.setMessage("");
        BigDecimal price = new BigDecimal("66.00");
        order.setGoodsPrice(price);
        order.setFreightPrice(BigDecimal.ZERO);
        order.setCouponPrice(BigDecimal.ZERO);
        order.setIntegralPrice(BigDecimal.ZERO);
        order.setGrouponPrice(BigDecimal.ZERO);
        order.setOrderPrice(price);
        order.setActualPrice(price);
        order.setPayId(payId);
        order.setAdminRemark(adminRemark);
        order.setAddTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        orderService.add(order);

        LitemallOrderGoods goods = new LitemallOrderGoods();
        goods.setOrderId(order.getId());
        goods.setGoodsId(1);
        goods.setGoodsSn("QUERY-TEST-GOODS");
        goods.setGoodsName("查询测试商品");
        goods.setProductId(1);
        goods.setNumber((short) 1);
        goods.setPrice(price);
        goods.setSpecifications(new String[]{"标准"});
        goods.setAddTime(LocalDateTime.now());
        goods.setUpdateTime(LocalDateTime.now());
        orderGoodsMapper.insertSelective(goods);
        return order;
    }

    @SuppressWarnings("unchecked")
    private List<OrderVo> list(String nickname, String consignee, String orderSn,
                               Integer userId, String mobile, String payId) {
        Map<String, Object> data = orderService.queryVoSelective(nickname, consignee, orderSn,
                userId, mobile, payId, null, null, null, 1, 50, "add_time", "desc");
        return (List<OrderVo>) data.get("list");
    }

    @Test
    public void nicknameIsBoundAsParameterAndCannotInjectSql() {
        insertOrder("QUERY-SQLI-1", 8001, "13980010001", "PAY-SQLI-1", null);

        // 旧实现将昵称直接拼接进 SQL，该输入会使条件恒真并返回全部订单；参数化后应无匹配
        List<OrderVo> rows = list("' OR '1'='1", null, null, null, null, null);
        assertEquals(0, rows.size());
        List<OrderVo> tail = list("x%' OR 1=1 --", null, null, null, null, null);
        assertEquals(0, tail.size());
    }

    @Test
    public void filtersByUserIdMobileAndPayId() {
        insertOrder("QUERY-FILTER-1", 8002, "13980020001", "PAY-FILTER-1", "重点跟进");
        insertOrder("QUERY-FILTER-2", 8003, "13980030001", "PAY-FILTER-2", null);

        List<OrderVo> byUser = list(null, null, null, 8002, null, null);
        assertEquals(1, byUser.size());
        assertEquals("QUERY-FILTER-1", byUser.get(0).getOrderSn());
        assertEquals("PAY-FILTER-1", byUser.get(0).getPayId());
        assertEquals("重点跟进", byUser.get(0).getAdminRemark());

        List<OrderVo> byMobile = list(null, null, null, null, "13980030001", null);
        assertEquals(1, byMobile.size());
        assertEquals("QUERY-FILTER-2", byMobile.get(0).getOrderSn());

        List<OrderVo> byPayId = list(null, null, null, null, null, "PAY-FILTER-1");
        assertEquals(1, byPayId.size());
        assertEquals("QUERY-FILTER-1", byPayId.get(0).getOrderSn());
    }

    @Test
    public void adminRemarkCanBeUpdatedAndCleared() {
        LitemallOrder order = insertOrder("QUERY-REMARK-1", 8004, "13980040001", null, null);
        assertNotNull(orderService.findById(order.getId()));

        LitemallOrder update = new LitemallOrder();
        update.setId(order.getId());
        update.setAdminRemark("已联系客户改地址");
        assertEquals(1, orderService.updateSelective(update));
        assertEquals("已联系客户改地址", orderService.findById(order.getId()).getAdminRemark());

        update.setAdminRemark("");
        assertEquals(1, orderService.updateSelective(update));
        LitemallOrder cleared = orderService.findById(order.getId());
        assertEquals("", cleared.getAdminRemark());
    }
}
