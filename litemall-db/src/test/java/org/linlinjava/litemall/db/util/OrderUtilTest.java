package org.linlinjava.litemall.db.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 订单状态工具单元测试：待评价订单范围包含用户确认收货与系统自动确认收货。
 */
public class OrderUtilTest {

    @Test
    public void pendingCommentStatusesIncludeConfirmAndAutoConfirm() {
        List<Short> status = OrderUtil.orderStatus(4);
        assertEquals(Arrays.asList(OrderUtil.STATUS_CONFIRM, OrderUtil.STATUS_AUTO_CONFIRM), status);
    }

    @Test
    public void otherOrderStatusFiltersUnchanged() {
        assertEquals(Arrays.asList(OrderUtil.STATUS_CREATE), OrderUtil.orderStatus(1));
        assertEquals(Arrays.asList(OrderUtil.STATUS_PAY), OrderUtil.orderStatus(2));
        assertEquals(Arrays.asList(OrderUtil.STATUS_SHIP), OrderUtil.orderStatus(3));
        assertNull(OrderUtil.orderStatus(0));
        assertNull(OrderUtil.orderStatus(9));
    }

    @Test
    public void orderSnSuffixAlwaysTakesLastSixDigits() {
        // 新格式 20 位：yyyyMMddHHmmss + 6 位随机数
        assertEquals("123456", OrderUtil.orderSnSuffix("20261230120000123456"));
        // 历史格式 14 位：yyyyMMdd + 6 位随机数
        assertEquals("654321", OrderUtil.orderSnSuffix("20261230654321"));
        assertEquals("ABC", OrderUtil.orderSnSuffix("ABC"));
        assertNull(OrderUtil.orderSnSuffix(null));
    }
}
