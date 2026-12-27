package org.linlinjava.litemall.admin.job;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.service.LitemallOrderGoodsService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 订单定时任务单元测试：系统自动确认收货时初始化待评价商品数量，使待评价订单数量正确。
 */
public class OrderJobTest {

    private static class StubOrderService extends LitemallOrderService {
        List<LitemallOrder> orders = Collections.emptyList();
        LitemallOrder updated;

        @Override
        public List<LitemallOrder> queryUnconfirm(int days) {
            return orders;
        }

        @Override
        public int updateWithOptimisticLocker(LitemallOrder order) {
            updated = order;
            return 1;
        }
    }

    private static class StubOrderGoodsService extends LitemallOrderGoodsService {
        Short comments = 0;

        @Override
        public Short getComments(Integer orderId) {
            return comments;
        }
    }

    @Test
    public void autoConfirmInitializesPendingCommentCount() {
        Map<String, String> configs = new HashMap<>();
        configs.put(SystemConfig.LITEMALL_ORDER_UNCONFIRM, "7");
        SystemConfig.setConfigs(configs);

        LitemallOrder order = new LitemallOrder();
        order.setId(5);
        order.setOrderStatus(OrderUtil.STATUS_SHIP);

        StubOrderService orderService = new StubOrderService();
        orderService.orders = Collections.singletonList(order);
        StubOrderGoodsService orderGoodsService = new StubOrderGoodsService();
        orderGoodsService.comments = 2;

        OrderJob job = new OrderJob();
        ReflectionTestUtils.setField(job, "orderService", orderService);
        ReflectionTestUtils.setField(job, "orderGoodsService", orderGoodsService);

        job.checkOrderUnconfirm();

        assertNotNull(orderService.updated);
        assertEquals(OrderUtil.STATUS_AUTO_CONFIRM, orderService.updated.getOrderStatus());
        assertEquals((short) 2, orderService.updated.getComments());
    }
}
