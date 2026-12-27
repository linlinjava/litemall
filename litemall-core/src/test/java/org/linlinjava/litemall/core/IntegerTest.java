package org.linlinjava.litemall.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integer 比较语义：缓存区间（-128~127）之外 == 比较的是对象引用，
 * 业务代码比较 Integer 值必须使用 equals，避免引用比较带来的隐性错误。
 */
public class IntegerTest {

    @Test
    public void integerComparisonSemantics() {
        Integer a = Integer.valueOf(512);
        int b = 512;
        Integer c = Integer.valueOf(512);

        // 与 int 比较触发自动拆箱，按值比较
        assertTrue(a == b);
        assertTrue(a.equals(b));
        // 512 超出缓存区间，两个 Integer 是不同对象
        assertFalse(a == c);
        assertTrue(a.equals(c));
    }

    @Test
    public void cachedIntegersShareReference() {
        Integer a = Integer.valueOf(127);
        Integer b = Integer.valueOf(127);
        assertTrue(a == b, "缓存区间内 Integer 共享对象");
    }
}