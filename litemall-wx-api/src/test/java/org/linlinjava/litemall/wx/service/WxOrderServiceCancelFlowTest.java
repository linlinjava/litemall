package org.linlinjava.litemall.wx.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.config.LitemallException;
import org.linlinjava.litemall.db.domain.LitemallCouponUser;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.service.LitemallCouponUserService;
import org.linlinjava.litemall.db.service.LitemallGoodsProductService;
import org.linlinjava.litemall.db.service.LitemallOrderGoodsService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 未支付订单取消事务核心（cancelUnpaidFlow）单元测试：
 * 与支付回调行锁串行后的状态权威复核、幂等退出、库存回库与优惠券返还同事务。
 * 依赖以手写替身注入，不依赖数据库与 Spring 上下文。
 */
public class WxOrderServiceCancelFlowTest {

    private static class StubOrderService extends LitemallOrderService {
        LitemallOrder locked;
        int updateResult = 1;
        int updateCalls;
        LitemallOrder updated;

        @Override
        public LitemallOrder selectByIdForUpdate(Integer orderId) {
            return locked;
        }

        @Override
        public int updateWithOptimisticLocker(LitemallOrder order) {
            updateCalls++;
            updated = order;
            return updateResult;
        }
    }

    private static class StubOrderGoodsService extends LitemallOrderGoodsService {
        List<LitemallOrderGoods> goods = new ArrayList<>();

        @Override
        public List<LitemallOrderGoods> queryByOid(Integer orderId) {
            return goods;
        }
    }

    private static class StubProductService extends LitemallGoodsProductService {
        int addResult = 1;
        final List<Integer> restored = new ArrayList<>();

        @Override
        public int addStock(Integer id, Short num) {
            restored.add(id);
            return addResult;
        }
    }

    private static class StubCouponUserService extends LitemallCouponUserService {
        List<LitemallCouponUser> byOrder = new ArrayList<>();
        final List<Integer> released = new ArrayList<>();

        @Override
        public List<LitemallCouponUser> findByOid(Integer orderId) {
            return byOrder;
        }

        @Override
        public int release(Integer userCouponId, Integer orderId) {
            released.add(userCouponId);
            return 1;
        }
    }

    private WxOrderService wxOrderService;
    private StubOrderService orderService;
    private StubOrderGoodsService orderGoodsService;
    private StubProductService productService;
    private StubCouponUserService couponUserService;

    @BeforeEach
    public void setUp() {
        wxOrderService = new WxOrderService();
        orderService = new StubOrderService();
        orderGoodsService = new StubOrderGoodsService();
        productService = new StubProductService();
        couponUserService = new StubCouponUserService();
        ReflectionTestUtils.setField(wxOrderService, "orderService", orderService);
        ReflectionTestUtils.setField(wxOrderService, "orderGoodsService", orderGoodsService);
        ReflectionTestUtils.setField(wxOrderService, "productService", productService);
        ReflectionTestUtils.setField(wxOrderService, "couponUserService", couponUserService);

        LitemallOrderGoods goods = new LitemallOrderGoods();
        goods.setProductId(22);
        goods.setNumber((short) 2);
        orderGoodsService.goods = Collections.singletonList(goods);

        LitemallCouponUser couponUser = new LitemallCouponUser();
        couponUser.setId(55);
        couponUserService.byOrder = Collections.singletonList(couponUser);
    }

    private static LitemallOrder order(Short status) {
        LitemallOrder order = new LitemallOrder();
        order.setId(1);
        order.setOrderSn("SN-CANCEL-TEST");
        order.setOrderStatus(status);
        order.setActualPrice(new BigDecimal("99.00"));
        return order;
    }

    @Test
    public void unpaidOrderIsCancelledWithStockAndCouponRestore() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);

        boolean cancelled = wxOrderService.cancelUnpaidFlow(1, OrderUtil.STATUS_CANCEL);

        assertTrue(cancelled);
        assertEquals(OrderUtil.STATUS_CANCEL, orderService.updated.getOrderStatus());
        assertNotNull(orderService.updated.getEndTime());
        assertEquals(Collections.singletonList(22), productService.restored);
        assertEquals(Collections.singletonList(55), couponUserService.released);
    }

    @Test
    public void autoCancelUsesTargetStatus() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);

        assertTrue(wxOrderService.cancelUnpaidFlow(1, OrderUtil.STATUS_AUTO_CANCEL));
        assertEquals(OrderUtil.STATUS_AUTO_CANCEL, orderService.updated.getOrderStatus());
    }

    @Test
    public void paidOrderCannotBeCancelled() {
        // 与支付回调并发：锁内发现已支付，幂等退出且不回库/不还券
        orderService.locked = order(OrderUtil.STATUS_PAY);

        assertFalse(wxOrderService.cancelUnpaidFlow(1, OrderUtil.STATUS_CANCEL));
        assertEquals(0, orderService.updateCalls);
        assertTrue(productService.restored.isEmpty());
        assertTrue(couponUserService.released.isEmpty());
    }

    @Test
    public void alreadyCancelledIsIdempotent() {
        for (Short status : new Short[]{OrderUtil.STATUS_CANCEL, OrderUtil.STATUS_AUTO_CANCEL, OrderUtil.STATUS_ADMIN_CANCEL}) {
            orderService.locked = order(status);
            assertFalse(wxOrderService.cancelUnpaidFlow(1, OrderUtil.STATUS_CANCEL), "status=" + status);
        }
        assertEquals(0, orderService.updateCalls);
    }

    @Test
    public void missingOrderIsIdempotent() {
        orderService.locked = null;
        assertFalse(wxOrderService.cancelUnpaidFlow(1, OrderUtil.STATUS_CANCEL));
    }

    @Test
    public void optimisticLockFailureThrows() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        orderService.updateResult = 0;
        assertThrows(LitemallException.class,
                () -> wxOrderService.cancelUnpaidFlow(1, OrderUtil.STATUS_CANCEL));
        assertTrue(productService.restored.isEmpty(), "更新失败不应回库");
    }

    @Test
    public void stockRestoreFailureThrows() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        productService.addResult = 0;
        assertThrows(LitemallException.class,
                () -> wxOrderService.cancelUnpaidFlow(1, OrderUtil.STATUS_CANCEL));
        assertTrue(couponUserService.released.isEmpty(), "回库失败不应继续还券");
    }
}