package org.linlinjava.litemall.core.util;

import java.security.SecureRandom;

/**
 * 随机字符串工具。
 * <p>
 * 使用 SecureRandom（密码学安全）而非 java.util.Random（48 位线性同余，输出可预测），
 * 避免短信验证码等安全敏感随机值被推算。
 */
public class CharUtil {

    private static final SecureRandom RANDOM = new SecureRandom();

    public static String getRandomString(Integer num) {
        String base = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < num; i++) {
            int number = RANDOM.nextInt(base.length());
            sb.append(base.charAt(number));
        }
        return sb.toString();
    }

    public static String getRandomNum(Integer num) {
        String base = "0123456789";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < num; i++) {
            int number = RANDOM.nextInt(base.length());
            sb.append(base.charAt(number));
        }
        return sb.toString();
    }

}