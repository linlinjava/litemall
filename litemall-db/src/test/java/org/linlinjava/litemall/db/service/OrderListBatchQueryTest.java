package org.linlinjava.litemall.db.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallGrouponMapper;
import org.linlinjava.litemall.db.dao.LitemallOrderGoodsMapper;
import org.linlinjava.litemall.db.dao.LitemallOrderMapper;
import org.linlinjava.litemall.db.domain.LitemallGroupon;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单列表批量查询契约（在真实 H2 MySQL 兼容库上执行 SQL）：
 * 一次按订单 id 集合取回订单商品与团购记录，只返回未删除记录、不越界到其他订单。
 */
@H2SpringBootTest
public class OrderListBatchQueryTest {

    @Autowired
    private LitemallOrderService orderService;
    @Autowired
    private LitemallOrderGoodsService orderGoodsService;
    @Autowired
    private LitemallGrouponService grouponService;
    @Autowired
    private LitemallOrderMapper orderMapper;
    @Autowired
    private LitemallOrderGoodsMapper orderGoodsMapper;
    @Autowired
    private LitemallGrouponMapper grouponMapper;

    private final List<Integer> createdOrderIds = new ArrayList<>();
    private final List<Integer> createdOrderGoodsIds = new ArrayList<>();
    private final List<Integer> createdGrouponIds = new ArrayList<>();

    @AfterEach
    public void cleanUp() {
        for (Integer id : createdGrouponIds) {
            grouponMapper.deleteByPrimaryKey(id);
        }
        for (Integer id : createdOrderGoodsIds) {
            orderGoodsMapper.deleteByPrimaryKey(id);
        }
        for (Integer id : createdOrderIds) {
            orderMapper.deleteByPrimaryKey(id);
        }
        createdGrouponIds.clear();
        createdOrderGoodsIds.clear();
        createdOrderIds.clear();
    }

    private LitemallOrder newOrder() {
        LitemallOrder order = new LitemallOrder();
        order.setUserId(1);
        order.setOrderSn("TEST-BATCH-" + System.nanoTime());
        order.setOrderStatus(OrderUtil.STATUS_CREATE);
        order.setConsignee("测试收货人");
        order.setMobile("13800000000");
        order.setAddress("测试地址");
        order.setGoodsPrice(BigDecimal.ZERO);
        order.setFreightPrice(BigDecimal.ZERO);
        order.setCouponPrice(BigDecimal.ZERO);
        order.setIntegralPrice(BigDecimal.ZERO);
        order.setGrouponPrice(BigDecimal.ZERO);
        order.setOrderPrice(BigDecimal.ZERO);
        order.setActualPrice(BigDecimal.ZERO);
        orderService.add(order);
        createdOrderIds.add(order.getId());
        return order;
    }

    private LitemallOrderGoods newOrderGoods(Integer orderId, String goodsName, boolean deleted) {
        LitemallOrderGoods orderGoods = new LitemallOrderGoods();
        orderGoods.setOrderId(orderId);
        orderGoods.setGoodsId(1);
        orderGoods.setGoodsName(goodsName);
        orderGoods.setProductId(1);
        orderGoods.setNumber((short) 1);
        orderGoods.setPrice(BigDecimal.TEN);
        orderGoods.setSpecifications(new String[]{"标准"});
        orderGoods.setPicUrl("");
        orderGoods.setDeleted(deleted);
        orderGoodsService.add(orderGoods);
        createdOrderGoodsIds.add(orderGoods.getId());
        return orderGoods;
    }

    private LitemallGroupon newGroupon(Integer orderId, boolean deleted) {
        LitemallGroupon groupon = new LitemallGroupon();
        groupon.setOrderId(orderId);
        groupon.setGrouponId(0);
        groupon.setRulesId(1);
        groupon.setUserId(1);
        groupon.setCreatorUserId(1);
        groupon.setStatus((short) 0);
        groupon.setDeleted(deleted);
        grouponService.createGroupon(groupon);
        createdGrouponIds.add(groupon.getId());
        return groupon;
    }

    @Test
    public void queryOrderGoodsByOrderIdsReturnsOnlyRequestedOrders() {
        LitemallOrder orderA = newOrder();
        LitemallOrder orderB = newOrder();
        LitemallOrder orderC = newOrder();

        LitemallOrderGoods a1 = newOrderGoods(orderA.getId(), "A-1", false);
        LitemallOrderGoods a2 = newOrderGoods(orderA.getId(), "A-2", false);
        newOrderGoods(orderA.getId(), "A-deleted", true);
        LitemallOrderGoods b1 = newOrderGoods(orderB.getId(), "B-1", false);
        newOrderGoods(orderC.getId(), "C-1", false);

        List<LitemallOrderGoods> result = orderGoodsService
                .queryByOrderIds(Arrays.asList(orderA.getId(), orderB.getId()));

        assertEquals(3, result.size());
        List<Integer> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (LitemallOrderGoods goods : result) {
            ids.add(goods.getId());
            names.add(goods.getGoodsName());
        }
        assertTrue(ids.containsAll(Arrays.asList(a1.getId(), a2.getId(), b1.getId())), "应返回两个订单的全部未删除商品");
        assertTrue(names.containsAll(Arrays.asList("A-1", "A-2", "B-1")));
    }

    @Test
    public void queryOrderGoodsWithEmptyOrNullIdsReturnsEmpty() {
        assertTrue(orderGoodsService.queryByOrderIds(Collections.<Integer>emptyList()).isEmpty());
        assertTrue(orderGoodsService.queryByOrderIds(null).isEmpty());
    }

    @Test
    public void queryGrouponByOrderIdsReturnsOnlyRequestedOrders() {
        LitemallOrder orderA = newOrder();
        LitemallOrder orderB = newOrder();
        LitemallOrder orderC = newOrder();

        LitemallGroupon a = newGroupon(orderA.getId(), false);
        newGroupon(orderA.getId(), true);
        newGroupon(orderC.getId(), false);

        List<LitemallGroupon> result = grouponService
                .queryByOrderIds(Arrays.asList(orderA.getId(), orderB.getId()));

        assertEquals(1, result.size());
        assertEquals(a.getId(), result.get(0).getId());
        assertEquals(orderA.getId(), result.get(0).getOrderId());
    }

    @Test
    public void queryGrouponWithEmptyOrNullIdsReturnsEmpty() {
        assertTrue(grouponService.queryByOrderIds(Collections.<Integer>emptyList()).isEmpty());
        assertTrue(grouponService.queryByOrderIds(null).isEmpty());
    }
}
