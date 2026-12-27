package org.linlinjava.litemall.wx.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.config.AcceptLitemallException;
import org.linlinjava.litemall.core.config.LitemallException;
import org.linlinjava.litemall.db.domain.LitemallGroupon;
import org.linlinjava.litemall.db.domain.LitemallGrouponRules;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.service.LitemallGrouponRulesService;
import org.linlinjava.litemall.db.service.LitemallGrouponService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.GrouponConstant;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 支付成功事务核心（payFlow）状态机单元测试：
 * 悲观锁重读后的幂等/状态守卫、金额复核、乐观锁兜底与团购同事务流转。
 * 依赖以手写替身注入（不依赖字节码生成库，兼容任意构建 JDK），不依赖数据库与 Spring 上下文。
 */
public class WxOrderServicePayFlowTest {

    /** 订单服务替身：可配置锁内重读结果与乐观锁更新结果 */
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

    /** 团购服务替身：内存表驱动 */
    private static class StubGrouponService extends LitemallGrouponService {
        final Map<Integer, LitemallGroupon> byId = new HashMap<>();
        final Map<Integer, List<LitemallGroupon>> joinRecords = new HashMap<>();
        int updateResult = 1;
        final List<LitemallGroupon> updated = new ArrayList<>();

        @Override
        public LitemallGroupon queryById(Integer id) {
            return byId.get(id);
        }

        @Override
        public int updateById(LitemallGroupon groupon) {
            updated.add(groupon);
            return updateResult;
        }

        @Override
        public List<LitemallGroupon> queryJoinRecord(Integer id) {
            List<LitemallGroupon> list = joinRecords.get(id);
            return list == null ? Collections.emptyList() : list;
        }
    }

    /** 团购规则服务替身 */
    private static class StubRulesService extends LitemallGrouponRulesService {
        LitemallGrouponRules rules;
        Integer queriedId;

        @Override
        public LitemallGrouponRules findById(Integer id) {
            queriedId = id;
            return rules;
        }
    }

    private WxOrderService wxOrderService;
    private StubOrderService orderService;
    private StubGrouponService grouponService;
    private StubRulesService grouponRulesService;

    @BeforeEach
    public void setUp() {
        wxOrderService = new WxOrderService();
        orderService = new StubOrderService();
        grouponService = new StubGrouponService();
        grouponRulesService = new StubRulesService();
        ReflectionTestUtils.setField(wxOrderService, "orderService", orderService);
        ReflectionTestUtils.setField(wxOrderService, "grouponService", grouponService);
        ReflectionTestUtils.setField(wxOrderService, "grouponRulesService", grouponRulesService);
    }

    private static LitemallOrder order(Short status) {
        LitemallOrder order = new LitemallOrder();
        order.setId(1);
        order.setOrderSn("SN-UNIT-TEST");
        order.setOrderStatus(status);
        order.setActualPrice(new BigDecimal("99.00"));
        return order;
    }

    private void payFlow(Integer grouponId, LitemallGrouponRules rules, String shareUrl) {
        wxOrderService.payFlow(1, "PAY-ID-1", "99.00", grouponId, rules, shareUrl);
    }

    @Test
    public void missingOrderIsRejected() {
        orderService.locked = null;
        assertThrows(LitemallException.class, () -> payFlow(null, null, null));
    }

    @Test
    public void alreadyPaidIsIdempotentAccept() {
        orderService.locked = order(OrderUtil.STATUS_PAY);
        // 并发双回调/历史重复回调：接受但不重复流转
        assertThrows(AcceptLitemallException.class, () -> payFlow(null, null, null));
        assertEquals(0, orderService.updateCalls, "已支付订单不应再次更新");
    }

    @Test
    public void cancelledOrderCannotBeRevived() {
        for (Short status : new Short[]{OrderUtil.STATUS_CANCEL, OrderUtil.STATUS_AUTO_CANCEL}) {
            orderService.locked = order(status);
            assertThrows(LitemallException.class, () -> payFlow(null, null, null),
                    "已取消订单不能流转为已支付 status=" + status);
        }
        assertEquals(0, orderService.updateCalls);
    }

    @Test
    public void amountMismatchIsRejected() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        assertThrows(LitemallException.class,
                () -> wxOrderService.payFlow(1, "PAY-ID-1", "98.00", null, null, null));
        assertEquals(0, orderService.updateCalls);
    }

    @Test
    public void successTransitionsOrderToPaid() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);

        payFlow(null, null, null);

        assertEquals(1, orderService.updateCalls);
        LitemallOrder updated = orderService.updated;
        assertEquals(OrderUtil.STATUS_PAY, updated.getOrderStatus());
        assertEquals("PAY-ID-1", updated.getPayId());
        assertNotNull(updated.getPayTime());
    }

    @Test
    public void optimisticLockFailureRollsBack() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        orderService.updateResult = 0;
        assertThrows(LitemallException.class, () -> payFlow(null, null, null));
    }

    @Test
    public void missingGrouponRecordRollsBack() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        // grouponService 内存表为空 → 团购记录不存在
        assertThrows(LitemallException.class, () -> payFlow(5, null, null));
    }

    @Test
    public void grouponUpdateFailureRollsBack() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        LitemallGroupon groupon = new LitemallGroupon();
        groupon.setId(5);
        groupon.setGrouponId(0);
        grouponService.byId.put(5, groupon);
        grouponService.updateResult = 0;
        assertThrows(LitemallException.class, () -> payFlow(5, new LitemallGrouponRules(), null));
    }

    @Test
    public void grouponIsActivatedWithShareUrl() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        LitemallGroupon groupon = new LitemallGroupon();
        groupon.setId(5);
        groupon.setGrouponId(0);
        grouponService.byId.put(5, groupon);

        payFlow(5, new LitemallGrouponRules(), "https://share.example");

        assertEquals(GrouponConstant.STATUS_ON, groupon.getStatus());
        assertEquals("https://share.example", groupon.getShareUrl());
    }

    @Test
    public void rulesAreLoadedWhenNotProvided() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);
        LitemallGroupon groupon = new LitemallGroupon();
        groupon.setId(5);
        groupon.setGrouponId(0);
        groupon.setRulesId(9);
        grouponService.byId.put(5, groupon);
        grouponRulesService.rules = new LitemallGrouponRules();

        payFlow(5, null, null);

        assertEquals(Integer.valueOf(9), grouponRulesService.queriedId);
    }

    @Test
    public void groupCompletesWhenMemberThresholdReached() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);

        // 参与者记录：挂在发起者 100 之下
        LitemallGroupon join = new LitemallGroupon();
        join.setId(5);
        join.setGrouponId(100);
        join.setStatus(GrouponConstant.STATUS_ON);
        grouponService.byId.put(5, join);
        grouponService.joinRecords.put(100, Collections.singletonList(join));

        LitemallGroupon source = new LitemallGroupon();
        source.setId(100);
        source.setStatus(GrouponConstant.STATUS_ON);
        grouponService.byId.put(100, source);

        LitemallGrouponRules rules = new LitemallGrouponRules();
        rules.setDiscountMember(2);

        payFlow(5, rules, null);

        // 达到成团门槛：参与者与发起者全部置为成功
        assertEquals(GrouponConstant.STATUS_SUCCEED, join.getStatus());
        assertEquals(GrouponConstant.STATUS_SUCCEED, source.getStatus());
        assertTrue(grouponService.updated.contains(source));
    }

    @Test
    public void groupNotCompleteKeepsOnStatus() {
        orderService.locked = order(OrderUtil.STATUS_CREATE);

        LitemallGroupon join = new LitemallGroupon();
        join.setId(5);
        join.setGrouponId(100);
        join.setStatus(GrouponConstant.STATUS_ON);
        grouponService.byId.put(5, join);
        grouponService.joinRecords.put(100, Collections.singletonList(join));

        LitemallGrouponRules rules = new LitemallGrouponRules();
        rules.setDiscountMember(3);

        payFlow(5, rules, null);

        // 1 名参与者 < 3-1：不成团，保持进行中，不应触碰发起者记录
        assertEquals(GrouponConstant.STATUS_ON, join.getStatus());
        assertTrue(grouponService.updated.stream().noneMatch(g -> Integer.valueOf(100).equals(g.getId())));
    }

    @Test
    public void zeroAmountOrderIsPaidThroughSameStateMachine() {
        // 零元单（优惠券全额抵扣）：走同一支付状态机，支付信息完整落库
        LitemallOrder zero = order(OrderUtil.STATUS_CREATE);
        zero.setActualPrice(new BigDecimal("0.00"));
        orderService.locked = zero;

        wxOrderService.payFlow(1, "ZERO_PAY_SN-UNIT-TEST", "0.00", null, null, null);

        assertEquals(OrderUtil.STATUS_PAY, orderService.updated.getOrderStatus());
        assertEquals("ZERO_PAY_SN-UNIT-TEST", orderService.updated.getPayId());
        assertNotNull(orderService.updated.getPayTime());
    }

    @Test
    public void amountCheckIsScaleInsensitive() {
        // 数值相等但小数位数不同的金额应通过复核（避免字符串比较的标度陷阱）
        LitemallOrder order = order(OrderUtil.STATUS_CREATE);
        order.setActualPrice(new BigDecimal("99.0"));
        orderService.locked = order;

        wxOrderService.payFlow(1, "PAY-ID-1", "99.00", null, null, null);

        assertEquals(1, orderService.updateCalls);
    }
}