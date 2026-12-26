package org.linlinjava.litemall.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 随机字符串工具单元测试：长度、字符集与随机性（SecureRandom 输出不应重复）。
 */
public class CharUtilTest {

    @Test
    public void randomStringLengthAndCharset() {
        for (int len : new int[]{1, 6, 32}) {
            String s = CharUtil.getRandomString(len);
            assertEquals(len, s.length());
            assertTrue(s.matches("[a-z0-9]+"), "字符集应为小写字母+数字: " + s);
        }
    }

    @Test
    public void randomNumIsDigitsOnly() {
        for (int len : new int[]{1, 4, 6, 32}) {
            String s = CharUtil.getRandomNum(len);
            assertEquals(len, s.length());
            assertTrue(s.matches("[0-9]+"), "验证码应为纯数字: " + s);
        }
    }

    @Test
    public void outputsAreUnpredictable() {
        // 32 位随机串重复概率可忽略；若退化为固定种子/常量将立即暴露
        assertNotEquals(CharUtil.getRandomString(32), CharUtil.getRandomString(32));
        assertNotEquals(CharUtil.getRandomNum(16), CharUtil.getRandomNum(16));
    }
}