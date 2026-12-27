package org.linlinjava.litemall.wx;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BigDecimal 运算语义：金额计算的基础契约。
 */
public class BigDecimalTest {

    @Test
    public void subtractAndMaxClampToZero() {
        BigDecimal a = new BigDecimal(0);
        BigDecimal b = new BigDecimal(1);
        BigDecimal c = a.subtract(b);
        BigDecimal d = c.max(new BigDecimal(0));

        assertEquals(new BigDecimal("-1"), c);
        assertEquals(0, d.compareTo(BigDecimal.ZERO), "负数金额应被 max(0) 收敛为 0");
    }

    @Test
    public void zeroComparisonMustBeScaleIndependent() {
        // equals 受标度影响："0.00" 与 "0" 不相等；金额判零必须用 compareTo
        assertFalse(new BigDecimal("0.00").equals(BigDecimal.ZERO));
        assertTrue(new BigDecimal("0.00").compareTo(BigDecimal.ZERO) == 0);
        assertTrue(new BigDecimal("0").compareTo(new BigDecimal("0.00")) == 0);
    }
}