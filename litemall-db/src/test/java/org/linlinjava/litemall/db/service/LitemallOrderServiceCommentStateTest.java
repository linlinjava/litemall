package org.linlinjava.litemall.db.service;

import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallOrderMapper;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderExample;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单待评价数量/待评价查询单元测试：
 * 待评价数量按订单剩余待评价商品数统计，全部评价完成后归零；
 * 待评价查询只返回 comments > 0 的确认收货订单（含系统自动确认）。
 */
public class LitemallOrderServiceCommentStateTest {

    private LitemallOrderService serviceWithMapper(final List<LitemallOrder> selectedOrders,
                                                   final LitemallOrderExample[] capturedExample) {
        LitemallOrderMapper mapper = (LitemallOrderMapper) Proxy.newProxyInstance(
                LitemallOrderMapper.class.getClassLoader(),
                new Class[]{LitemallOrderMapper.class},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return method.invoke(this, args);
                    }
                    if ("selectByExampleSelective".equals(method.getName())) {
                        return selectedOrders;
                    }
                    if ("selectByExample".equals(method.getName())) {
                        capturedExample[0] = (LitemallOrderExample) args[0];
                        return new ArrayList<LitemallOrder>();
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        LitemallOrderService service = new LitemallOrderService();
        ReflectionTestUtils.setField(service, "litemallOrderMapper", mapper);
        return service;
    }

    private static LitemallOrder order(short status, Short comments) {
        LitemallOrder order = new LitemallOrder();
        order.setOrderStatus(status);
        order.setComments(comments);
        return order;
    }

    @Test
    public void orderInfoSumsPendingCommentGoods() {
        List<LitemallOrder> orders = Arrays.asList(
                order(OrderUtil.STATUS_CREATE, (short) 0),
                order(OrderUtil.STATUS_SHIP, (short) 0),
                order(OrderUtil.STATUS_CONFIRM, (short) 2),
                order(OrderUtil.STATUS_AUTO_CONFIRM, (short) 1),
                // 全部商品评价完成，不计入待评价
                order(OrderUtil.STATUS_CONFIRM, (short) 0),
                // 评价超期，不计入待评价
                order(OrderUtil.STATUS_AUTO_CONFIRM, (short) 0));

        LitemallOrderService service = serviceWithMapper(orders, new LitemallOrderExample[1]);
        @SuppressWarnings("unchecked")
        Map<Object, Object> info = service.orderInfo(1);

        assertEquals(1, info.get("unpaid"));
        assertEquals(0, info.get("unship"));
        assertEquals(1, info.get("unrecv"));
        assertEquals(3, info.get("uncomment"));
    }

    @Test
    public void pendingCommentQueryOnlySelectsUncommentedConfirmedOrders() {
        LitemallOrderExample[] captured = new LitemallOrderExample[1];
        LitemallOrderService service = serviceWithMapper(new ArrayList<>(), captured);
        try {
            service.queryUncommentByOrderStatus(1, OrderUtil.orderStatus(4), 1, 10, null, null);

            List<String> conditions = captured[0].getOredCriteria().get(0).getCriteria().stream()
                    .map(criterion -> criterion.getCondition())
                    .collect(Collectors.toList());
            assertTrue(conditions.contains("user_id ="));
            assertTrue(conditions.contains("order_status in"));
            assertTrue(conditions.contains("comments >"));
            assertTrue(conditions.contains("deleted ="));
        } finally {
            PageHelper.clearPage();
        }
    }
}
