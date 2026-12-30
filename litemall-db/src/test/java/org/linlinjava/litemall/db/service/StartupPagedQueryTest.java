package org.linlinjava.litemall.db.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallGrouponRules;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.linlinjava.litemall.db.util.GrouponConstant;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动恢复所用的游标分页查询契约（在真实 H2 MySQL 兼容库上执行 SQL）：
 * 只返回符合条件的未删除记录，按 id 严格升序，逐批不重不漏。
 */
@H2SpringBootTest
public class StartupPagedQueryTest {

    @Autowired
    private LitemallOrderService orderService;
    @Autowired
    private LitemallGrouponRulesService rulesService;

    private final List<Integer> createdOrderIds = new ArrayList<>();
    private final List<Integer> createdRuleIds = new ArrayList<>();

    @AfterEach
    public void cleanUp() {
        for (Integer id : createdOrderIds) {
            orderService.deleteById(id);
        }
        for (Integer id : createdRuleIds) {
            rulesService.delete(id);
        }
        createdOrderIds.clear();
        createdRuleIds.clear();
    }

    private LitemallOrder newOrder(Short status, boolean deleted) {
        LitemallOrder order = new LitemallOrder();
        order.setUserId(1);
        order.setOrderSn("TEST-PAGE-" + System.nanoTime());
        order.setOrderStatus(status);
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
        order.setDeleted(deleted);
        orderService.add(order);
        createdOrderIds.add(order.getId());
        return order;
    }

    /** 按游标逐批收集全部未支付订单 id，同时校验分页不变量 */
    private List<Integer> collectUnpaidIds(int limit) {
        List<Integer> ids = new ArrayList<>();
        int lastId = 0;
        while (true) {
            List<LitemallOrder> page = orderService.queryUnpaidAfterId(lastId, limit);
            if (page.isEmpty()) {
                break;
            }
            assertTrue(page.size() <= limit, "每批返回条数不应超过 limit");
            for (LitemallOrder order : page) {
                assertTrue(order.getId() > lastId, "应按 id 严格升序返回");
                assertEquals(OrderUtil.STATUS_CREATE, order.getOrderStatus(), "只应返回待支付订单");
                lastId = order.getId();
                ids.add(order.getId());
            }
        }
        assertEquals(ids.size(), new HashSet<>(ids).size(), "批次之间不应出现重复记录");
        return ids;
    }

    @Test
    public void queryUnpaidAfterIdPagesThroughCreatedOrders() {
        List<Integer> before = collectUnpaidIds(3);

        List<Integer> added = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            added.add(newOrder(OrderUtil.STATUS_CREATE, false).getId());
        }
        LitemallOrder paid = newOrder(OrderUtil.STATUS_PAY, false);
        LitemallOrder deleted = newOrder(OrderUtil.STATUS_CREATE, true);

        List<Integer> after = collectUnpaidIds(3);

        assertTrue(after.containsAll(before), "原有未支付订单不应遗漏");
        assertTrue(after.containsAll(added), "新增未支付订单应全部被分页查到");
        assertEquals(before.size() + added.size(), after.size(), "只应多出新增的未支付订单");
        assertFalse(after.contains(paid.getId()), "已支付订单不应返回");
        assertFalse(after.contains(deleted.getId()), "逻辑删除订单不应返回");
    }

    private LitemallGrouponRules newRule(Short status) {
        LitemallGrouponRules rule = new LitemallGrouponRules();
        rule.setGoodsId(1);
        rule.setGoodsName("测试团购规则");
        rule.setDiscount(new BigDecimal("5"));
        rule.setDiscountMember(2);
        rule.setExpireTime(LocalDateTime.now().plusDays(1));
        rule.setStatus(status);
        rulesService.createRules(rule);
        createdRuleIds.add(rule.getId());
        return rule;
    }

    @Test
    public void queryByStatusAfterIdPagesThroughActiveRules() {
        List<Integer> added = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            added.add(newRule(GrouponConstant.RULE_STATUS_ON).getId());
        }
        LitemallGrouponRules down = newRule(GrouponConstant.RULE_STATUS_DOWN_ADMIN);

        List<Integer> ids = new ArrayList<>();
        int lastId = 0;
        while (true) {
            List<LitemallGrouponRules> page =
                    rulesService.queryByStatusAfterId(GrouponConstant.RULE_STATUS_ON, lastId, 2);
            if (page.isEmpty()) {
                break;
            }
            assertTrue(page.size() <= 2, "每批返回条数不应超过 limit");
            for (LitemallGrouponRules rule : page) {
                assertTrue(rule.getId() > lastId, "应按 id 严格升序返回");
                assertEquals(GrouponConstant.RULE_STATUS_ON, rule.getStatus(), "只应返回进行中的规则");
                lastId = rule.getId();
                ids.add(rule.getId());
            }
        }

        assertTrue(ids.containsAll(added), "新增的进行中规则应全部被分页查到");
        assertFalse(ids.contains(down.getId()), "已下线的规则不应返回");
        assertEquals(ids.size(), new HashSet<>(ids).size(), "批次之间不应出现重复记录");
    }
}
