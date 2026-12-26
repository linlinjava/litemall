package org.linlinjava.litemall.wx.util;

import com.auth0.jwt.JWT;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 微信端 JWT 单元测试：密钥外置与 fail-fast、签发/校验往返、
 * 篡改与换钥拒绝、2 小时有效期不放宽。
 */
public class JwtHelperTest {

    private static final String SECRET_A = "unit-test-secret-A-0123456789abcdef";
    private static final String SECRET_B = "unit-test-secret-B-0123456789abcdef";

    private final JwtHelper helper = new JwtHelper();

    @BeforeEach
    public void setUp() {
        JwtHelper.configure(SECRET_A);
    }

    private static void resetSecret() throws Exception {
        Field f = JwtHelper.class.getDeclaredField("secret");
        f.setAccessible(true);
        f.set(null, null);
    }

    @Test
    public void createAndVerifyRoundTrip() {
        String token = helper.createToken(123);
        assertNotNull(token);
        assertEquals(Integer.valueOf(123), helper.verifyTokenAndGetUserId(token));
    }

    @Test
    public void tamperedTokenIsRejected() {
        String token = helper.createToken(123);
        assertEquals(Integer.valueOf(0), helper.verifyTokenAndGetUserId(token + "x"));
        assertEquals(Integer.valueOf(0), helper.verifyTokenAndGetUserId("not-a-jwt"));
    }

    @Test
    public void tokenSignedWithOtherSecretIsRejected() {
        String token = helper.createToken(123);
        JwtHelper.configure(SECRET_B);
        assertEquals(Integer.valueOf(0), helper.verifyTokenAndGetUserId(token));
    }

    @Test
    public void legacyPublicSecretIsRejected() {
        assertThrows(IllegalStateException.class, () -> JwtHelper.configure("X-Litemall-Token"));
    }

    @Test
    public void shortSecretIsRejected() {
        assertThrows(IllegalStateException.class, () -> JwtHelper.configure("short-secret"));
    }

    @Test
    public void blankSecretFallsBackToRandom() {
        JwtHelper.configure("   ");
        assertNotNull(helper.createToken(1));
    }

    @Test
    public void unconfiguredSecretFallsBackToRandomPerBoot() {
        JwtHelper.configure(null);
        String token = helper.createToken(7);
        assertNotNull(token);
        assertEquals(Integer.valueOf(7), helper.verifyTokenAndGetUserId(token));

        // 再次"重启"生成新随机密钥：旧 token 必须失效
        JwtHelper.configure(null);
        assertEquals(Integer.valueOf(0), helper.verifyTokenAndGetUserId(token));
    }

    @Test
    public void uninitializedSecretFailsFast() throws Exception {
        resetSecret();
        assertThrows(IllegalStateException.class, () -> helper.createToken(1));
    }

    @Test
    public void tokenLifetimeIsTwoHours() {
        String token = helper.createToken(1);
        DecodedJWT jwt = JWT.decode(token);
        long lifetimeSeconds = (jwt.getExpiresAt().getTime() - jwt.getIssuedAt().getTime()) / 1000;
        assertEquals(7200L, lifetimeSeconds, "有效期应保持 2 小时，不放宽");
        assertEquals("LITEMALL", jwt.getIssuer());
    }

    @Test
    public void configuredSecretsAreTrimmed() {
        JwtHelper.configure("  " + SECRET_A + "  ");
        String token = helper.createToken(9);
        assertEquals(Integer.valueOf(9), helper.verifyTokenAndGetUserId(token));
    }
}