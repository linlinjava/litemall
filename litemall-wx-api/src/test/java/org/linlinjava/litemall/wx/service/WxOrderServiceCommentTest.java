package org.linlinjava.litemall.wx.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallComment;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.service.LitemallCommentService;
import org.linlinjava.litemall.db.service.LitemallOrderGoodsService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 订单商品评价单元测试：
 * 评价完成后按订单商品重新统计待评价数量，全部评价完成后数量归零，
 * 使“待评价”列表与数量保持正确。
 */
public class WxOrderServiceCommentTest {

    private static class StubOrderService extends LitemallOrderService {
        LitemallOrder order;
        int updateResult = 1;
        LitemallOrder updated;

        @Override
        public LitemallOrder findById(Integer userId, Integer orderId) {
            return order;
        }

        @Override
        public int updateWithOptimisticLocker(LitemallOrder order) {
            updated = order;
            return updateResult;
        }
    }

    private static class StubOrderGoodsService extends LitemallOrderGoodsService {
        LitemallOrderGoods orderGoods;
        Short remainingComments = 0;
        LitemallOrderGoods updated;

        @Override
        public LitemallOrderGoods findById(Integer id) {
            return orderGoods;
        }

        @Override
        public void updateById(LitemallOrderGoods orderGoods) {
            updated = orderGoods;
        }

        @Override
        public Short getComments(Integer orderId) {
            return remainingComments;
        }
    }

    private static class StubCommentService extends LitemallCommentService {
        final List<LitemallComment> saved = new ArrayList<>();

        @Override
        public int save(LitemallComment comment) {
            comment.setId(88);
            saved.add(comment);
            return 1;
        }
    }

    private WxOrderService orderService;
    private StubOrderService stubOrderService;
    private StubOrderGoodsService stubOrderGoodsService;
    private StubCommentService stubCommentService;

    @BeforeEach
    public void setUp() {
        orderService = new WxOrderService();
        stubOrderService = new StubOrderService();
        stubOrderGoodsService = new StubOrderGoodsService();
        stubCommentService = new StubCommentService();
        ReflectionTestUtils.setField(orderService, "orderService", stubOrderService);
        ReflectionTestUtils.setField(orderService, "orderGoodsService", stubOrderGoodsService);
        ReflectionTestUtils.setField(orderService, "commentService", stubCommentService);
    }

    private LitemallOrder order(short status, Short comments) {
        LitemallOrder order = new LitemallOrder();
        order.setId(100);
        order.setUserId(1);
        order.setOrderStatus(status);
        order.setComments(comments);
        return order;
    }

    private LitemallOrderGoods orderGoods(Integer comment) {
        LitemallOrderGoods orderGoods = new LitemallOrderGoods();
        orderGoods.setId(10);
        orderGoods.setOrderId(100);
        orderGoods.setGoodsId(5);
        orderGoods.setComment(comment);
        return orderGoods;
    }

    @Test
    @SuppressWarnings("unchecked")
    public void commentingLastGoodsResetsPendingCommentCountToZero() {
        stubOrderService.order = order(OrderUtil.STATUS_CONFIRM, (short) 1);
        stubOrderGoodsService.orderGoods = orderGoods(0);
        stubOrderGoodsService.remainingComments = 0;

        Object response = orderService.comment(1,
                "{\"orderGoodsId\":10,\"content\":\"很好\",\"star\":5,\"hasPicture\":false}");

        Map<String, Object> result = (Map<String, Object>) response;
        assertEquals(0, result.get("errno"));

        assertEquals(1, stubCommentService.saved.size());
        LitemallComment comment = stubCommentService.saved.get(0);
        assertNotNull(comment.getId());
        assertEquals(1, comment.getUserId());
        assertEquals((byte) 0, comment.getType());
        assertEquals(5, comment.getValueId());
        assertEquals((short) 5, comment.getStar());

        assertEquals(88, stubOrderGoodsService.updated.getComment());
        assertNotNull(stubOrderService.updated);
        assertEquals((short) 0, stubOrderService.updated.getComments().shortValue());
    }

    @Test
    public void pendingCommentCountIsRecomputedFromOrderGoods() {
        // 订单上的历史数量即使有偏差，也以订单商品实际待评价数量为准
        stubOrderService.order = order(OrderUtil.STATUS_AUTO_CONFIRM, (short) 5);
        stubOrderGoodsService.orderGoods = orderGoods(0);
        stubOrderGoodsService.remainingComments = 1;

        Object response = orderService.comment(1,
                "{\"orderGoodsId\":10,\"content\":\"不错\",\"star\":4,\"hasPicture\":false}");

        Map<String, Object> result = (Map<String, Object>) response;
        assertEquals(0, result.get("errno"));
        assertEquals((short) 1, stubOrderService.updated.getComments().shortValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void unconfirmedOrderCannotBeCommented() {
        stubOrderService.order = order(OrderUtil.STATUS_SHIP, (short) 0);
        stubOrderGoodsService.orderGoods = orderGoods(0);

        Object response = orderService.comment(1,
                "{\"orderGoodsId\":10,\"content\":\"很好\",\"star\":5,\"hasPicture\":false}");

        Map<String, Object> result = (Map<String, Object>) response;
        assertEquals(725, result.get("errno"));
        assertEquals(0, stubCommentService.saved.size());
        assertEquals(null, stubOrderService.updated);
    }
}
