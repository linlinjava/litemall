package org.linlinjava.litemall.wx.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallGroupon;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.service.LitemallGrouponService;
import org.linlinjava.litemall.db.service.LitemallOrderGoodsService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单列表批量查询契约：一次取回当前页所有订单的商品与团购记录，
 * 不再逐单查询（N+1），且每个订单的参团标记与商品列表归属正确。
 */
public class WxOrderServiceOrderListTest {

    private static class StubOrderService extends LitemallOrderService {
        List<LitemallOrder> orders = new ArrayList<>();

        @Override
        public List<LitemallOrder> queryByOrderStatus(Integer userId, List<Short> orderStatus,
                                                      Integer page, Integer limit, String sort, String order) {
            return orders;
        }
    }

    private static class StubOrderGoodsService extends LitemallOrderGoodsService {
        List<LitemallOrderGoods> batchResult = new ArrayList<>();
        final List<List<Integer>> batchCalls = new ArrayList<>();
        int singleCalls;

        @Override
        public List<LitemallOrderGoods> queryByOrderIds(List<Integer> orderIds) {
            batchCalls.add(new ArrayList<>(orderIds));
            return batchResult;
        }

        @Override
        public List<LitemallOrderGoods> queryByOid(Integer orderId) {
            singleCalls++;
            throw new AssertionError("订单列表不应逐单查询订单商品");
        }
    }

    private static class StubGrouponService extends LitemallGrouponService {
        List<LitemallGroupon> batchResult = new ArrayList<>();
        final List<List<Integer>> batchCalls = new ArrayList<>();
        int singleCalls;

        @Override
        public List<LitemallGroupon> queryByOrderIds(List<Integer> orderIds) {
            batchCalls.add(new ArrayList<>(orderIds));
            return batchResult;
        }

        @Override
        public LitemallGroupon queryByOrderId(Integer orderId) {
            singleCalls++;
            throw new AssertionError("订单列表不应逐单查询团购记录");
        }
    }

    private WxOrderService wxOrderService;
    private StubOrderService stubOrderService;
    private StubOrderGoodsService stubOrderGoodsService;
    private StubGrouponService stubGrouponService;

    @BeforeEach
    public void setUp() {
        wxOrderService = new WxOrderService();
        stubOrderService = new StubOrderService();
        stubOrderGoodsService = new StubOrderGoodsService();
        stubGrouponService = new StubGrouponService();
        ReflectionTestUtils.setField(wxOrderService, "orderService", stubOrderService);
        ReflectionTestUtils.setField(wxOrderService, "orderGoodsService", stubOrderGoodsService);
        ReflectionTestUtils.setField(wxOrderService, "grouponService", stubGrouponService);
    }

    private LitemallOrder order(int id, String orderSn) {
        LitemallOrder order = new LitemallOrder();
        order.setId(id);
        order.setUserId(1);
        order.setOrderSn(orderSn);
        order.setOrderStatus(OrderUtil.STATUS_CREATE);
        order.setActualPrice(new BigDecimal("12.34"));
        order.setAftersaleStatus((short) 0);
        return order;
    }

    private LitemallOrderGoods orderGoods(int id, int orderId, String goodsName) {
        LitemallOrderGoods orderGoods = new LitemallOrderGoods();
        orderGoods.setId(id);
        orderGoods.setOrderId(orderId);
        orderGoods.setGoodsName(goodsName);
        orderGoods.setNumber((short) 2);
        orderGoods.setPicUrl("/pic/" + id + ".png");
        orderGoods.setSpecifications(new String[]{"标准"});
        orderGoods.setPrice(new BigDecimal("5.00"));
        return orderGoods;
    }

    private LitemallGroupon groupon(int id, int orderId) {
        LitemallGroupon groupon = new LitemallGroupon();
        groupon.setId(id);
        groupon.setOrderId(orderId);
        return groupon;
    }

    @Test
    @SuppressWarnings("unchecked")
    public void listLoadsGoodsAndGrouponInBatch() {
        LitemallOrder order1 = order(101, "20261230210000123456");
        LitemallOrder order2 = order(102, "20261230210000654321");
        stubOrderService.orders = Arrays.asList(order1, order2);
        stubGrouponService.batchResult = Collections.singletonList(groupon(1, 101));
        stubOrderGoodsService.batchResult = Arrays.asList(
                orderGoods(11, 101, "商品A"),
                orderGoods(12, 101, "商品B"),
                orderGoods(13, 102, "商品C"));

        Object response = wxOrderService.list(1, 0, 1, 10, "add_time", "desc");

        Map<String, Object> result = (Map<String, Object>) response;
        assertEquals(0, result.get("errno"));
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        List<Map<String, Object>> list = (List<Map<String, Object>>) data.get("list");
        assertEquals(2, list.size());

        Map<String, Object> vo1 = list.get(0);
        assertEquals(101, vo1.get("id"));
        assertEquals("20261230210000123456", vo1.get("orderSn"));
        assertEquals("未付款", vo1.get("orderStatusText"));
        assertEquals(true, vo1.get("isGroupin"));
        List<Map<String, Object>> goods1 = (List<Map<String, Object>>) vo1.get("goodsList");
        assertEquals(2, goods1.size());
        assertEquals("商品A", goods1.get(0).get("goodsName"));
        assertEquals("商品B", goods1.get(1).get("goodsName"));

        Map<String, Object> vo2 = list.get(1);
        assertEquals(102, vo2.get("id"));
        assertEquals(false, vo2.get("isGroupin"));
        List<Map<String, Object>> goods2 = (List<Map<String, Object>>) vo2.get("goodsList");
        assertEquals(1, goods2.size());
        assertEquals("商品C", goods2.get(0).get("goodsName"));

        // 商品与团购各只查一次，且传入当前页全部订单 id；没有逐单查询
        assertEquals(1, stubOrderGoodsService.batchCalls.size());
        assertEquals(Arrays.asList(101, 102), stubOrderGoodsService.batchCalls.get(0));
        assertEquals(0, stubOrderGoodsService.singleCalls);
        assertEquals(1, stubGrouponService.batchCalls.size());
        assertEquals(Arrays.asList(101, 102), stubGrouponService.batchCalls.get(0));
        assertEquals(0, stubGrouponService.singleCalls);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void listWithNoOrdersReturnsEmptyWithoutQueryingRelations() {
        stubOrderService.orders = Collections.emptyList();

        Object response = wxOrderService.list(1, 0, 1, 10, "add_time", "desc");

        Map<String, Object> result = (Map<String, Object>) response;
        assertEquals(0, result.get("errno"));
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertTrue(((List<Map<String, Object>>) data.get("list")).isEmpty());
        assertTrue(stubOrderGoodsService.batchCalls.isEmpty());
        assertTrue(stubGrouponService.batchCalls.isEmpty());
        assertEquals(0, stubOrderGoodsService.singleCalls);
        assertEquals(0, stubGrouponService.singleCalls);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void listOrderWithoutGoodsStillRendersEmptyGoodsList() {
        LitemallOrder order1 = order(201, "20261230210000000001");
        stubOrderService.orders = Collections.singletonList(order1);
        stubOrderGoodsService.batchResult = Collections.emptyList();
        stubGrouponService.batchResult = Collections.emptyList();

        Object response = wxOrderService.list(1, 0, 1, 10, "add_time", "desc");

        Map<String, Object> result = (Map<String, Object>) response;
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        List<Map<String, Object>> list = (List<Map<String, Object>>) data.get("list");
        assertEquals(1, list.size());
        assertEquals(false, list.get(0).get("isGroupin"));
        assertTrue(((List<Map<String, Object>>) list.get(0).get("goodsList")).isEmpty());
    }
}
