package org.linlinjava.litemall.admin.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.notify.NotifyService;
import org.linlinjava.litemall.core.notify.NotifyType;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 订单批量发货与管理员备注契约测试：
 * 批量发货必须先整体校验再更新，任何一条不合法则不更新任何订单；
 * 备注仅写入备注字段并去除首尾空白，超长拒绝。
 */
public class AdminOrderOperationTest {

    private static class StubOrderService extends LitemallOrderService {
        final Map<String, LitemallOrder> bySn = new HashMap<>();
        final Map<Integer, LitemallOrder> byId = new HashMap<>();
        final List<LitemallOrder> updated = new ArrayList<>();
        LitemallOrder lastSelectiveUpdate;

        @Override
        public LitemallOrder findBySn(String orderSn) {
            return bySn.get(orderSn);
        }

        @Override
        public LitemallOrder findById(Integer orderId) {
            return byId.get(orderId);
        }

        @Override
        public int updateWithOptimisticLocker(LitemallOrder order) {
            updated.add(order);
            return 1;
        }

        @Override
        public int updateSelective(LitemallOrder order) {
            lastSelectiveUpdate = order;
            return 1;
        }
    }

    private static class StubNotifyService extends NotifyService {
        int smsCount;

        @Override
        public void notifySmsTemplate(String phoneNumber, NotifyType notifyType, String[] params) {
            smsCount++;
        }
    }

    private static class StubLogHelper extends LogHelper {
        String lastAction;
        String lastResult;

        @Override
        public void logOrderSucceed(String action, String result) {
            lastAction = action;
            lastResult = result;
        }
    }

    private AdminOrderService service;
    private StubOrderService orderService;
    private StubNotifyService notifyService;
    private StubLogHelper logHelper;

    @BeforeEach
    public void setUp() {
        service = new AdminOrderService();
        orderService = new StubOrderService();
        notifyService = new StubNotifyService();
        logHelper = new StubLogHelper();
        ReflectionTestUtils.setField(service, "orderService", orderService);
        ReflectionTestUtils.setField(service, "notifyService", notifyService);
        ReflectionTestUtils.setField(service, "logHelper", logHelper);
    }

    private static int errno(Object response) {
        return (Integer) ((Map<?, ?>) response).get("errno");
    }

    private LitemallOrder paidOrder(String orderSn, int id) {
        LitemallOrder order = new LitemallOrder();
        order.setId(id);
        order.setOrderSn(orderSn);
        order.setOrderStatus(OrderUtil.STATUS_PAY);
        order.setMobile("13800000000");
        orderService.bySn.put(orderSn, order);
        return order;
    }

    @Test
    public void batchShipRejectsEmptyItems() {
        assertEquals(401, errno(service.batchShip("{\"items\":[]}")));
        assertEquals(401, errno(service.batchShip("{\"items\":null}")));
    }

    @Test
    public void batchShipRejectsOrderInWrongStatusWithoutUpdatingAnything() {
        LitemallOrder valid = paidOrder("SHIP-OK-1", 1);
        LitemallOrder unpaid = new LitemallOrder();
        unpaid.setId(2);
        unpaid.setOrderSn("SHIP-UNPAID-2");
        unpaid.setOrderStatus(OrderUtil.STATUS_CREATE);
        orderService.bySn.put(unpaid.getOrderSn(), unpaid);

        Object response = service.batchShip("{\"items\":["
                + "{\"orderSn\":\"SHIP-OK-1\",\"shipChannel\":\"SF\",\"shipSn\":\"SF001\"},"
                + "{\"orderSn\":\"SHIP-UNPAID-2\",\"shipChannel\":\"SF\",\"shipSn\":\"SF002\"}]}");

        assertEquals(620, errno(response));
        assertEquals(0, orderService.updated.size(), "整体校验失败时不应更新任何订单");
        assertEquals(OrderUtil.STATUS_PAY, valid.getOrderStatus(), "校验失败不应修改订单状态");
        assertEquals(0, notifyService.smsCount);
    }

    @Test
    public void batchShipRejectsDuplicateAndUnknownOrders() {
        paidOrder("SHIP-DUP-1", 3);
        Object duplicate = service.batchShip("{\"items\":["
                + "{\"orderSn\":\"SHIP-DUP-1\",\"shipChannel\":\"SF\",\"shipSn\":\"SF011\"},"
                + "{\"orderSn\":\"SHIP-DUP-1\",\"shipChannel\":\"SF\",\"shipSn\":\"SF012\"}]}");
        assertEquals(620, errno(duplicate));

        Object unknown = service.batchShip("{\"items\":["
                + "{\"orderSn\":\"NOT-EXISTS\",\"shipChannel\":\"SF\",\"shipSn\":\"SF013\"}]}");
        assertEquals(620, errno(unknown));
        assertEquals(0, orderService.updated.size());
    }

    @Test
    public void batchShipUpdatesAllOrdersAndNotifies() {
        paidOrder("SHIP-OK-11", 11);
        paidOrder("SHIP-OK-12", 12);

        Object response = service.batchShip("{\"items\":["
                + "{\"orderSn\":\"SHIP-OK-11\",\"shipChannel\":\"SF\",\"shipSn\":\"SF101\"},"
                + "{\"orderSn\":\"SHIP-OK-12\",\"shipChannel\":\"YTO\",\"shipSn\":\"YTO102\"}]}");

        assertEquals(0, errno(response));
        assertEquals(2, orderService.updated.size());
        LitemallOrder first = orderService.updated.get(0);
        assertEquals(OrderUtil.STATUS_SHIP, first.getOrderStatus());
        assertEquals("SF", first.getShipChannel());
        assertEquals("SF101", first.getShipSn());
        assertNotNull(first.getShipTime());
        assertEquals(2, notifyService.smsCount);
        assertEquals("批量发货", logHelper.lastAction);
    }

    @Test
    public void remarkTrimsAndPersistsOnlyRemarkField() {
        LitemallOrder order = new LitemallOrder();
        order.setId(21);
        order.setOrderSn("REMARK-21");
        orderService.byId.put(21, order);

        Object response = service.remark("{\"orderId\":21,\"remark\":\"  客户要求改地址  \"}");

        assertEquals(0, errno(response));
        LitemallOrder captured = orderService.lastSelectiveUpdate;
        assertNotNull(captured);
        assertEquals(Integer.valueOf(21), captured.getId());
        assertEquals("客户要求改地址", captured.getAdminRemark());
        assertNull(captured.getOrderStatus(), "备注接口不应修改订单状态字段");
        assertNull(captured.getShipSn());
        assertEquals("备注", logHelper.lastAction);
    }

    @Test
    public void remarkRejectsMissingOrTooLongInput() {
        LitemallOrder order = new LitemallOrder();
        order.setId(22);
        order.setOrderSn("REMARK-22");
        orderService.byId.put(22, order);

        assertEquals(401, errno(service.remark("{\"orderId\":22}")));
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 256; i++) {
            longText.append('a');
        }
        Object tooLong = service.remark("{\"orderId\":22,\"remark\":\"" + longText + "\"}");
        assertEquals(402, errno(tooLong));
        assertNull(orderService.lastSelectiveUpdate);
    }
}
