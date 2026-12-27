package org.linlinjava.litemall.admin.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.config.AcceptLitemallException;
import org.linlinjava.litemall.core.config.LitemallException;
import org.linlinjava.litemall.db.domain.LitemallAftersale;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.service.LitemallAftersaleService;
import org.linlinjava.litemall.db.service.LitemallGoodsProductService;
import org.linlinjava.litemall.db.service.LitemallOrderGoodsService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.AftersaleConstant;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 售后退款事务核心（refundFlow）单元测试：
 * 订单行锁串行后的状态权威复核、幂等退出、按数据库持久化类型决定是否回库。
 * 依赖以手写替身注入，不依赖数据库与 Spring 上下文。
 */
public class AdminAftersaleServiceRefundFlowTest {

    private static class StubOrderService extends LitemallOrderService {
        LitemallOrder locked;
        final List<Short> aftersaleStatusUpdates = new ArrayList<>();

        @Override
        public LitemallOrder selectByIdForUpdate(Integer orderId) {
            return locked;
        }

        @Override
        public void updateAftersaleStatus(Integer orderId, Short status) {
            aftersaleStatusUpdates.add(status);
        }
    }

    private static class StubAftersaleService extends LitemallAftersaleService {
        LitemallAftersale aftersale;
        int updateCalls;

        @Override
        public LitemallAftersale findById(Integer id) {
            return aftersale;
        }

        @Override
        public void updateById(LitemallAftersale aftersale) {
            updateCalls++;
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

    private AdminAftersaleService adminAftersaleService;
    private StubOrderService orderService;
    private StubAftersaleService aftersaleService;
    private StubOrderGoodsService orderGoodsService;
    private StubProductService productService;

    @BeforeEach
    public void setUp() {
        adminAftersaleService = new AdminAftersaleService();
        orderService = new StubOrderService();
        aftersaleService = new StubAftersaleService();
        orderGoodsService = new StubOrderGoodsService();
        productService = new StubProductService();
        ReflectionTestUtils.setField(adminAftersaleService, "orderService", orderService);
        ReflectionTestUtils.setField(adminAftersaleService, "aftersaleService", aftersaleService);
        ReflectionTestUtils.setField(adminAftersaleService, "orderGoodsService", orderGoodsService);
        ReflectionTestUtils.setField(adminAftersaleService, "goodsProductService", productService);

        LitemallOrder order = new LitemallOrder();
        order.setId(1);
        order.setOrderSn("SN-AFTERSALE-TEST");
        orderService.locked = order;

        LitemallOrderGoods goods = new LitemallOrderGoods();
        goods.setProductId(22);
        goods.setNumber((short) 1);
        orderGoodsService.goods = Collections.singletonList(goods);
    }

    private LitemallAftersale aftersale(Short status, Short type) {
        LitemallAftersale aftersale = new LitemallAftersale();
        aftersale.setId(9);
        aftersale.setOrderId(1);
        aftersale.setStatus(status);
        aftersale.setType(type);
        aftersaleService.aftersale = aftersale;
        return aftersale;
    }

    @Test
    public void goodsRequiredRefundRestoresStock() {
        aftersale(AftersaleConstant.STATUS_RECEPT, AftersaleConstant.TYPE_GOODS_REQUIRED);

        adminAftersaleService.refundFlow(9, 1);

        assertEquals(AftersaleConstant.STATUS_REFUND, aftersaleService.aftersale.getStatus());
        assertEquals(1, aftersaleService.updateCalls);
        assertEquals(Collections.singletonList(AftersaleConstant.STATUS_REFUND), orderService.aftersaleStatusUpdates);
        assertEquals(Collections.singletonList(22), productService.restored);
    }

    @Test
    public void refundOnlyDoesNotRestoreStock() {
        // 仅退款（不退货）：不回库，类型以数据库记录为准
        aftersale(AftersaleConstant.STATUS_RECEPT, AftersaleConstant.TYPE_GOODS_MISS);

        adminAftersaleService.refundFlow(9, 1);

        assertEquals(AftersaleConstant.STATUS_REFUND, aftersaleService.aftersale.getStatus());
        assertTrue(productService.restored.isEmpty());
    }

    @Test
    public void alreadyRefundedIsIdempotentAccept() {
        aftersale(AftersaleConstant.STATUS_REFUND, AftersaleConstant.TYPE_GOODS_REQUIRED);

        assertThrows(AcceptLitemallException.class, () -> adminAftersaleService.refundFlow(9, 1));
        assertEquals(0, aftersaleService.updateCalls);
        assertTrue(productService.restored.isEmpty(), "已退款不应重复回库");
    }

    @Test
    public void wrongStatusIsRejected() {
        for (Short status : new Short[]{AftersaleConstant.STATUS_INIT, AftersaleConstant.STATUS_REQUEST,
                AftersaleConstant.STATUS_REJECT, AftersaleConstant.STATUS_CANCEL}) {
            aftersale(status, AftersaleConstant.TYPE_GOODS_REQUIRED);
            assertThrows(LitemallException.class, () -> adminAftersaleService.refundFlow(9, 1), "status=" + status);
        }
        assertTrue(productService.restored.isEmpty());
    }

    @Test
    public void missingOrderIsRejected() {
        aftersale(AftersaleConstant.STATUS_RECEPT, AftersaleConstant.TYPE_GOODS_REQUIRED);
        orderService.locked = null;
        assertThrows(LitemallException.class, () -> adminAftersaleService.refundFlow(9, 1));
    }

    @Test
    public void missingAftersaleIsRejected() {
        aftersaleService.aftersale = null;
        assertThrows(LitemallException.class, () -> adminAftersaleService.refundFlow(9, 1));
    }

    @Test
    public void stockRestoreFailureThrows() {
        aftersale(AftersaleConstant.STATUS_RECEPT, AftersaleConstant.TYPE_GOODS_REQUIRED);
        productService.addResult = 0;
        assertThrows(LitemallException.class, () -> adminAftersaleService.refundFlow(9, 1));
    }
}