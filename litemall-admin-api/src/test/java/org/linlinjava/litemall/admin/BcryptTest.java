package org.linlinjava.litemall.admin;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.util.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理端密码编码器：BCrypt 加盐哈希与校验。
 */
public class BcryptTest {

    @Test
    public void encodeAndMatchesRoundTrip() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        String rawPassword = "aaaaaa";
        String encoded = encoder.encode(rawPassword);

        assertTrue(encoder.matches(rawPassword, encoded));
        assertFalse(encoder.matches("aaaaab", encoded));
    }

    @Test
    public void eachEncodeUsesFreshSalt() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        String first = encoder.encode("aaaaaa");
        String second = encoder.encode("aaaaaa");
        assertNotEquals(first, second, "同一口令两次编码应使用不同盐");
        assertTrue(encoder.matches("aaaaaa", first));
        assertTrue(encoder.matches("aaaaaa", second));
    }
}