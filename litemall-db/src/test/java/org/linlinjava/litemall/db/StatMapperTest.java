package org.linlinjava.litemall.db;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallOrderGoodsMapper;
import org.linlinjava.litemall.db.dao.LitemallOrderMapper;
import org.linlinjava.litemall.db.dao.StatMapper;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 经营统计 SQL：按日分组聚合，仅统计已完成订单（401 用户确认 / 402 系统确认）。
 * 种子数据不含订单，测试自行构造订单与订单商品后验证聚合结果。
 */
@H2SpringBootTest
public class StatMapperTest {

    private static final LocalDateTime DAY = LocalDateTime.of(2026, 12, 27, 10, 0);
    private static final String DAY_KEY = "2026-12-27";

    @Autowired
    private StatMapper statMapper;
    @Autowired
    private LitemallOrderMapper orderMapper;
    @Autowired
    private LitemallOrderGoodsMapper orderGoodsMapper;

    @Test
    public void statUserGroupsByDay() {
        List<Map> rows = statMapper.statUser(null, null);
        assertFalse(rows.isEmpty(), "种子用户数据应产生统计行");
        for (Map row : rows) {
            assertEquals(10, String.valueOf(row.get("day")).length(), "day 应为 yyyy-MM-dd");
            assertTrue(((Number) row.get("users")).intValue() >= 1);
        }
    }

    @Test
    public void statOrderAggregatesCompletedOrdersOnly() {
        insertOrder("STAT-ORDER-1", (short) 401, "100.00");
        insertOrder("STAT-ORDER-2", (short) 402, "50.00");
        // 未支付订单不应计入
        insertOrder("STAT-ORDER-3", (short) 101, "999.00");

        Map row = findDayRow(statMapper.statOrder(null, null));
        assertNotNull(row, "已完成订单应产生统计行");
        assertEquals(2, ((Number) row.get("orders")).intValue());
        assertEquals(1, ((Number) row.get("customers")).intValue());
        assertEquals(150.0, ((Number) row.get("amount")).doubleValue(), 0.001);
        assertEquals(150.0, ((Number) row.get("pcr")).doubleValue(), 0.001);
    }

    @Test
    public void statGoodsAggregatesOrderGoods() {
        LitemallOrder order = insertOrder("STAT-GOODS-ORDER", (short) 401, "50.00");
        insertOrderGoods(order.getId(), (short) 2, "10.00");
        insertOrderGoods(order.getId(), (short) 1, "30.00");

        Map row = findDayRow(statMapper.statGoods(null, null));
        assertNotNull(row, "订单商品应产生统计行");
        assertEquals(1, ((Number) row.get("orders")).intValue());
        assertEquals(3, ((Number) row.get("products")).intValue());
        assertEquals(50.0, ((Number) row.get("amount")).doubleValue(), 0.001);
    }

    private Map findDayRow(List<Map> rows) {
        for (Map row : rows) {
            if (DAY_KEY.equals(String.valueOf(row.get("day")))) {
                return row;
            }
        }
        return null;
    }

    @Test
    public void statOrderRespectsDateRange() {
        LocalDateTime inRangeDay = LocalDateTime.of(2031, 3, 5, 12, 0);
        insertOrder("STAT-RANGE-1", (short) 401, "88.00", inRangeDay);

        List<Map> rows = statMapper.statOrder(LocalDateTime.of(2031, 3, 1, 0, 0), LocalDateTime.of(2031, 4, 1, 0, 0));
        boolean found = false;
        for (Map row : rows) {
            if ("2031-03-05".equals(String.valueOf(row.get("day")))) {
                found = true;
                assertEquals(88.0, ((Number) row.get("amount")).doubleValue(), 0.001);
            }
        }
        assertTrue(found, "日期范围内应包含 2031-03-05 的统计行");

        List<Map> excluded = statMapper.statOrder(LocalDateTime.of(2031, 4, 1, 0, 0), LocalDateTime.of(2031, 5, 1, 0, 0));
        for (Map row : excluded) {
            assertFalse("2031-03-05".equals(String.valueOf(row.get("day"))), "日期范围外不应包含 2031-03-05");
        }
    }

    private LitemallOrder insertOrder(String orderSn, short status, String actualPrice) {
        return insertOrder(orderSn, status, actualPrice, DAY);
    }

    private LitemallOrder insertOrder(String orderSn, short status, String actualPrice, LocalDateTime addTime) {
        LitemallOrder order = new LitemallOrder();
        order.setUserId(1);
        order.setOrderSn(orderSn);
        order.setOrderStatus(status);
        order.setConsignee("统计测试收货人");
        order.setMobile("13800000000");
        order.setAddress("统计测试地址");
        BigDecimal price = new BigDecimal(actualPrice);
        order.setGoodsPrice(price);
        order.setFreightPrice(BigDecimal.ZERO);
        order.setCouponPrice(BigDecimal.ZERO);
        order.setIntegralPrice(BigDecimal.ZERO);
        order.setGrouponPrice(BigDecimal.ZERO);
        order.setOrderPrice(price);
        order.setActualPrice(price);
        order.setAddTime(addTime);
        orderMapper.insertSelective(order);
        return order;
    }

    private void insertOrderGoods(Integer orderId, short number, String price) {
        LitemallOrderGoods goods = new LitemallOrderGoods();
        goods.setOrderId(orderId);
        goods.setGoodsId(1);
        goods.setGoodsSn("STAT-GOODS");
        goods.setGoodsName("统计测试商品");
        goods.setProductId(1);
        goods.setNumber(number);
        goods.setPrice(new BigDecimal(price));
        goods.setSpecifications(new String[]{"标准"});
        goods.setAddTime(DAY);
        orderGoodsMapper.insertSelective(goods);
    }
}