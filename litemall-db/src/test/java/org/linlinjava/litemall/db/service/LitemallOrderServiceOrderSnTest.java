package org.linlinjava.litemall.db.service;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallOrderMapper;
import org.linlinjava.litemall.db.domain.LitemallOrderExample;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单号生成单元测试：
 * 格式为 yyyyMMddHHmmss + 6 位随机数字（20 位），判重覆盖全部订单（不限当前用户、含逻辑删除），
 * 冲突重试有上限，超过上限抛异常。
 */
public class LitemallOrderServiceOrderSnTest {

    private static final DateTimeFormatter PREFIX_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static class CountingMapper {
        final List<LitemallOrderExample> examples = new ArrayList<>();
        final int[] counts;
        int calls;

        CountingMapper(int... counts) {
            this.counts = counts;
        }

        LitemallOrderMapper proxy() {
            return (LitemallOrderMapper) Proxy.newProxyInstance(
                    LitemallOrderMapper.class.getClassLoader(),
                    new Class[]{LitemallOrderMapper.class},
                    (p, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return method.invoke(this, args);
                        }
                        if ("countByExample".equals(method.getName())) {
                            examples.add((LitemallOrderExample) args[0]);
                            int index = Math.min(calls, counts.length - 1);
                            calls++;
                            return (long) counts[index];
                        }
                        throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private LitemallOrderService service(CountingMapper mapper) {
        LitemallOrderService service = new LitemallOrderService();
        ReflectionTestUtils.setField(service, "litemallOrderMapper", mapper.proxy());
        return service;
    }

    @Test
    public void orderSnIsTimestampPlusSixRandomDigits() {
        CountingMapper mapper = new CountingMapper(0);

        String before = LocalDateTime.now().format(PREFIX_FORMAT);
        String orderSn = service(mapper).generateOrderSn();
        String after = LocalDateTime.now().format(PREFIX_FORMAT);

        assertTrue(orderSn.matches("\\d{20}"), "订单号应为 20 位数字：" + orderSn);
        String prefix = orderSn.substring(0, 14);
        assertTrue(prefix.compareTo(before) >= 0 && prefix.compareTo(after) <= 0,
                "订单号前缀应为当前时间：" + orderSn);
        assertEquals(1, mapper.calls);
    }

    @Test
    public void duplicateCheckIsGlobalAndIncludesDeletedOrders() {
        CountingMapper mapper = new CountingMapper(0);

        String orderSn = service(mapper).generateOrderSn();

        assertEquals(1, mapper.examples.size());
        List<LitemallOrderExample.Criterion> criteria =
                mapper.examples.get(0).getOredCriteria().get(0).getCriteria();
        // 只按 order_sn 判重：不带 user_id 与 deleted 条件，与唯一索引 uk_order_sn 范围一致
        assertEquals(1, criteria.size());
        assertEquals("order_sn =", criteria.get(0).getCondition());
        assertEquals(orderSn, criteria.get(0).getValue());
    }

    @Test
    public void collisionRetriesUntilUniqueSnIsFound() {
        CountingMapper mapper = new CountingMapper(1, 1, 0);

        String orderSn = service(mapper).generateOrderSn();

        assertEquals(3, mapper.calls);
        assertTrue(orderSn.matches("\\d{20}"));
    }

    @Test
    public void persistentCollisionFailsAfterRetryLimit() {
        CountingMapper mapper = new CountingMapper(1);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service(mapper).generateOrderSn());

        assertEquals(10, mapper.calls);
        assertTrue(ex.getMessage().contains("订单号生成失败"));
    }
}
