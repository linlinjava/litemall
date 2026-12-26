package org.linlinjava.litemall.core.util.bcrypt;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BCrypt 密码散列单元测试：加盐哈希、校验、错误密码拒绝与非法盐拒绝。
 */
public class BCryptHashTest {

    @Test
    public void hashAndCheckRoundTrip() {
        String hashed = BCrypt.hashpw("s3cret-Pass", BCrypt.gensalt());
        assertTrue(BCrypt.checkpw("s3cret-Pass", hashed));
        assertFalse(BCrypt.checkpw("wrong-pass", hashed));
    }

    @Test
    public void saltMakesHashesUnique() {
        String h1 = BCrypt.hashpw("same-password", BCrypt.gensalt());
        String h2 = BCrypt.hashpw("same-password", BCrypt.gensalt());
        assertNotEquals(h1, h2, "相同密码两次哈希应因随机盐而不同");
        assertTrue(BCrypt.checkpw("same-password", h1));
        assertTrue(BCrypt.checkpw("same-password", h2));
    }

    @Test
    public void invalidSaltIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", null));
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "too-short"));
        assertThrows(IllegalArgumentException.class, () -> BCrypt.gensalt(3));
        assertThrows(IllegalArgumentException.class, () -> BCrypt.gensalt(32));
    }
}