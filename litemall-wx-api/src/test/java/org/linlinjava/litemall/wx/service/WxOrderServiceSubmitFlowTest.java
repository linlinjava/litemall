package org.linlinjava.litemall.wx.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.config.LitemallException;
import org.linlinjava.litemall.db.domain.LitemallCart;
import org.linlinjava.litemall.db.domain.LitemallGroupon;
import org.linlinjava.litemall.db.domain.LitemallGrouponRules;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.service.LitemallCartService;
import org.linlinjava.litemall.db.service.LitemallCouponUserService;
import org.linlinjava.litemall.db.service.LitemallGoodsProductService;
import org.linlinjava.litemall.db.service.LitemallGrouponRulesService;
import org.linlinjava.litemall.db.service.LitemallGrouponService;
import org.linlinjava.litemall.db.service.LitemallOrderGoodsService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.GrouponConstant;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 下单事务核心（submitFlow）单元测试：
 * 优惠券原子抢占（防双花）、库存条件扣减、团购参团锁内复核（防超员/重复参团）。
 * 依赖以手写替身注入，不依赖数据库与 Spring 上下文。
 */
public class WxOrderServiceSubmitFlowTest {

    private static class StubOrderService extends LitemallOrderService {
        int addCalls;

        @Override
        public int add(LitemallOrder order) {
            addCalls++;
            order.setId(1001);
            return 1;
        }
    }

    private static class StubOrderGoodsService extends LitemallOrderGoodsService {
        final List<LitemallOrderGoods> added = new ArrayList<>();

        @Override
        public int add(LitemallOrderGoods orderGoods) {
            added.add(orderGoods);
            return 1;
        }
    }

    private static class StubCartService extends LitemallCartService {
        Integer clearedUserId;
        Integer deletedCartId;

        @Override
        public void clearGoods(Integer userId) {
            clearedUserId = userId;
        }

        @Override
        public void deleteById(Integer id) {
            deletedCartId = id;
        }
    }

    private static class StubProductService extends LitemallGoodsProductService {
        int reduceResult = 1;
        final List<Integer> reduced = new ArrayList<>();

        @Override
        public int reduceStock(Integer id, Short num) {
            reduced.add(id);
            return reduceResult;
        }
    }

    private static class StubCouponUserService extends LitemallCouponUserService {
        int claimResult = 1;
        Integer claimedUserId;
        Integer claimedCouponUserId;
        Integer claimedOrderId;

        @Override
        public int claim(Integer userId, Integer userCouponId, Integer orderId) {
            claimedUserId = userId;
            claimedCouponUserId = userCouponId;
            claimedOrderId = orderId;
            return claimResult;
        }
    }

    private static class StubGrouponService extends LitemallGrouponService {
        LitemallGroupon base;
        int joinCount;
        boolean joined;
        final List<LitemallGroupon> created = new ArrayList<>();

        @Override
        public LitemallGroupon queryByIdForUpdate(Integer id) {
            return base;
        }

        @Override
        public int countGroupon(Integer grouponId) {
            return joinCount;
        }

        @Override
        public boolean hasJoin(Integer userId, Integer grouponId) {
            return joined;
        }

        @Override
        public int createGroupon(LitemallGroupon groupon) {
            created.add(groupon);
            groupon.setId(2001);
            return 1;
        }
    }

    private static class StubRulesService extends LitemallGrouponRulesService {
        LitemallGrouponRules rules;

        @Override
        public LitemallGrouponRules findById(Integer id) {
            return rules;
        }
    }

    private WxOrderService wxOrderService;
    private StubOrderService orderService;
    private StubOrderGoodsService orderGoodsService;
    private StubCartService cartService;
    private StubProductService productService;
    private StubCouponUserService couponUserService;
    private StubGrouponService grouponService;
    private StubRulesService grouponRulesService;

    @BeforeEach
    public void setUp() {
        wxOrderService = new WxOrderService();
        orderService = new StubOrderService();
        orderGoodsService = new StubOrderGoodsService();
        cartService = new StubCartService();
        productService = new StubProductService();
        couponUserService = new StubCouponUserService();
        grouponService = new StubGrouponService();
        grouponRulesService = new StubRulesService();
        ReflectionTestUtils.setField(wxOrderService, "orderService", orderService);
        ReflectionTestUtils.setField(wxOrderService, "orderGoodsService", orderGoodsService);
        ReflectionTestUtils.setField(wxOrderService, "cartService", cartService);
        ReflectionTestUtils.setField(wxOrderService, "productService", productService);
        ReflectionTestUtils.setField(wxOrderService, "couponUserService", couponUserService);
        ReflectionTestUtils.setField(wxOrderService, "grouponService", grouponService);
        ReflectionTestUtils.setField(wxOrderService, "grouponRulesService", grouponRulesService);
    }

    private static LitemallOrder order() {
        LitemallOrder order = new LitemallOrder();
        order.setUserId(7);
        order.setOrderSn("SN-SUBMIT-TEST");
        order.setActualPrice(new BigDecimal("99.00"));
        return order;
    }

    private static List<LitemallCart> goods() {
        LitemallCart cart = new LitemallCart();
        cart.setUserId(7);
        cart.setGoodsId(11);
        cart.setProductId(22);
        cart.setGoodsSn("G-11");
        cart.setGoodsName("测试商品");
        cart.setPrice(new BigDecimal("99.00"));
        cart.setNumber((short) 1);
        cart.setSpecifications(new String[]{"标准"});
        return Collections.singletonList(cart);
    }

    private Integer submitFlow(Integer couponId, Integer userCouponId, Integer rulesId, Integer linkId) {
        return wxOrderService.submitFlow(7, order(), goods(), 0, couponId, userCouponId, rulesId, linkId);
    }

    @Test
    public void plainOrderSucceeds() {
        Integer orderId = submitFlow(0, 0, null, null);
        assertEquals(Integer.valueOf(1001), orderId);
        assertEquals(1, orderGoodsService.added.size());
        assertEquals(Integer.valueOf(7), cartService.clearedUserId);
        assertEquals(1, productService.reduced.size());
    }

    @Test
    public void couponIsClaimedAtomicallyWithOrderBinding() {
        Integer orderId = submitFlow(5, 55, null, null);
        assertEquals(Integer.valueOf(1001), orderId);
        assertEquals(Integer.valueOf(7), couponUserService.claimedUserId);
        assertEquals(Integer.valueOf(55), couponUserService.claimedCouponUserId);
        assertEquals(orderId, couponUserService.claimedOrderId);
    }

    @Test
    public void concurrentCouponUseIsRejected() {
        // 条件更新影响行数为 0：券已被其他订单并发占用
        couponUserService.claimResult = 0;
        assertThrows(LitemallException.class, () -> submitFlow(5, 55, null, null));
    }

    @Test
    public void insufficientStockIsRejected() {
        productService.reduceResult = 0;
        assertThrows(LitemallException.class, () -> submitFlow(0, 0, null, null));
    }

    private void prepareGroupon(int discountMember) {
        LitemallGrouponRules rules = new LitemallGrouponRules();
        rules.setDiscountMember(discountMember);
        grouponRulesService.rules = rules;
        LitemallGroupon base = new LitemallGroupon();
        base.setId(3001);
        base.setCreatorUserId(8);
        base.setShareUrl("https://share.example");
        grouponService.base = base;
    }

    @Test
    public void joinGrouponSucceedsUnderCapacity() {
        prepareGroupon(3);
        grouponService.joinCount = 1;

        submitFlow(0, 0, 9, 3001);

        assertEquals(1, grouponService.created.size());
        LitemallGroupon created = grouponService.created.get(0);
        assertEquals(Integer.valueOf(3001), created.getGrouponId());
        assertEquals(Integer.valueOf(8), created.getCreatorUserId());
        assertEquals(GrouponConstant.STATUS_NONE, created.getStatus());
        assertEquals("https://share.example", created.getShareUrl());
    }

    @Test
    public void fullGrouponIsRejected() {
        prepareGroupon(3);
        // 已有 2 名参与者 = 3-1，满员
        grouponService.joinCount = 2;
        assertThrows(LitemallException.class, () -> submitFlow(0, 0, 9, 3001));
        assertTrue(grouponService.created.isEmpty());
    }

    @Test
    public void duplicateJoinIsRejected() {
        prepareGroupon(3);
        grouponService.joined = true;
        assertThrows(LitemallException.class, () -> submitFlow(0, 0, 9, 3001));
        assertTrue(grouponService.created.isEmpty());
    }

    @Test
    public void joiningOwnGrouponIsRejected() {
        prepareGroupon(3);
        grouponService.base.setCreatorUserId(7);
        assertThrows(LitemallException.class, () -> submitFlow(0, 0, 9, 3001));
        assertTrue(grouponService.created.isEmpty());
    }

    @Test
    public void missingBaseGrouponIsRejected() {
        prepareGroupon(3);
        grouponService.base = null;
        assertThrows(LitemallException.class, () -> submitFlow(0, 0, 9, 3001));
    }

    @Test
    public void openGrouponCreatesRootRecord() {
        prepareGroupon(3);
        submitFlow(0, 0, 9, null);
        assertEquals(1, grouponService.created.size());
        LitemallGroupon created = grouponService.created.get(0);
        assertEquals(Integer.valueOf(0), created.getGrouponId());
        assertEquals(Integer.valueOf(7), created.getCreatorUserId());
    }
}