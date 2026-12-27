package org.linlinjava.litemall.core.util.bcrypt;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BCrypt 盐格式校验与已知向量：非法盐必须 fail-fast，
 * 防止弱格式盐进入密码存储链路。
 */
public class BCryptTest {

    @Test
    public void hashpwSaltIsNull() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", null));
    }

    @Test
    public void hashpwSaltTooShort() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "foo"));
    }

    @Test
    public void hashpwInvalidSaltVersion() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "+2a$10$....................."));
    }

    @Test
    public void hashpwInvalidSaltVersion2() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "$1a$10$....................."));
    }

    @Test
    public void hashpwInvalidSaltRevision() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "$2+$10$....................."));
    }

    @Test
    public void hashpwInvalidSaltRevision2() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "$2a+10$....................."));
    }

    @Test
    public void hashpwSaltTooShort2() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "$2a$10+....................."));
    }

    @Test
    public void hashpwMissingSaltRounds() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "$2$a10$....................."));
    }

    @Test
    public void hashpwTooLittleRounds() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "$2a$03$......................"));
    }

    @Test
    public void hashpwTooManyRounds() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.hashpw("foo", "$2a$32$......................"));
    }

    @Test
    public void hashpwKnownVectors() {
        assertEquals(
                "$2a$10$......................0li5vIK0lccG/IXHAOP2wBncDW/oa2u",
                BCrypt.hashpw("foo", "$2a$10$......................"));
        assertEquals(
                "$2$09$......................GlnmyWmDnFB.MnSSUnFsiPvHsC2KPBm",
                BCrypt.hashpw("foo", "$2$09$......................"));
    }

    @Test
    public void gensaltTooLittleRounds() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.gensalt(3));
    }

    @Test
    public void gensaltTooManyRounds() {
        assertThrows(IllegalArgumentException.class, () -> BCrypt.gensalt(32));
    }

    @Test
    public void checkpw() {
        assertFalse(BCrypt.checkpw("foo", "$2a$10$......................"));

        String hashed = BCrypt.hashpw("foo", BCrypt.gensalt());
        assertTrue(BCrypt.checkpw("foo", hashed));
        assertFalse(BCrypt.checkpw("bar", hashed));
    }
}