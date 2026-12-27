package org.linlinjava.litemall.db.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 敏感字段序列化防护契约：
 * 管理员/会员的密码哈希禁止随任何响应序列化输出（只写不读），微信会话密钥与
 * openid 完全忽略；同时密码仍可从请求体反序列化写入，保证创建/重置流程不受影响。
 * 该契约作用于域对象本身，覆盖所有直接返回实体的查询/详情/创建接口；
 * toString 同样对敏感字段脱敏，防止实体被意外打印进日志。
 */
public class SensitiveFieldSerializationTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void adminPasswordNeverSerialized() throws Exception {
        LitemallAdmin admin = new LitemallAdmin();
        admin.setId(1);
        admin.setUsername("admin");
        admin.setPassword("$2a$10$abcdefghijklmnopqrstuv");

        String json = mapper.writeValueAsString(admin);

        assertFalse(json.contains("password"), "管理员响应不应包含密码字段: " + json);
        assertFalse(json.contains("$2a$"), "管理员响应不应包含密码哈希值: " + json);
    }

    @Test
    public void adminPasswordStillDeserializable() throws Exception {
        LitemallAdmin admin = mapper.readValue(
                "{\"username\":\"admin\",\"password\":\"vqyqwd205\"}", LitemallAdmin.class);

        assertEquals("vqyqwd205", admin.getPassword(), "创建管理员时密码应能从请求体写入");
    }

    @Test
    public void userSensitiveFieldsNeverSerialized() throws Exception {
        LitemallUser user = new LitemallUser();
        user.setId(1);
        user.setUsername("user");
        user.setPassword("$2a$10$abcdefghijklmnopqrstuv");
        user.setSessionKey("session-key-secret");
        user.setWeixinOpenid("openid-secret");

        String json = mapper.writeValueAsString(user);

        assertFalse(json.contains("password"), "会员响应不应包含密码字段: " + json);
        assertFalse(json.contains("sessionKey"), "会员响应不应包含会话密钥字段: " + json);
        assertFalse(json.contains("weixinOpenid"), "会员响应不应包含 openid 字段: " + json);
        assertFalse(json.contains("session-key-secret"), "会员响应不应包含会话密钥值");
        assertFalse(json.contains("openid-secret"), "会员响应不应包含 openid 值");
    }

    @Test
    public void userPasswordStillDeserializable() throws Exception {
        LitemallUser user = mapper.readValue("{\"password\":\"vqyqwd205\"}", LitemallUser.class);

        assertEquals("vqyqwd205", user.getPassword(), "密码应能从请求体写入（只写不读）");
    }

    @Test
    public void userSessionKeyAndOpenidIgnoredOnInput() throws Exception {
        LitemallUser user = mapper.readValue(
                "{\"sessionKey\":\"evil\",\"weixinOpenid\":\"evil\"}", LitemallUser.class);

        assertNull(user.getSessionKey(), "会话密钥不应接受客户端写入");
        assertNull(user.getWeixinOpenid(), "openid 不应接受客户端写入");
    }

    @Test
    public void adminToStringMasksPassword() {
        LitemallAdmin admin = new LitemallAdmin();
        admin.setUsername("admin");
        admin.setPassword("$2a$10$abcdefghijklmnopqrstuv");

        String text = admin.toString();

        assertFalse(text.contains("$2a$"), "toString 不应输出密码哈希值: " + text);
        assertTrue(text.contains("password=[PROTECTED]"), "密码字段应以脱敏占位符呈现");
        assertTrue(text.contains("username=admin"), "非敏感字段应保留便于排障");
    }

    @Test
    public void userToStringMasksSecrets() {
        LitemallUser user = new LitemallUser();
        user.setUsername("user");
        user.setPassword("$2a$10$abcdefghijklmnopqrstuv");
        user.setSessionKey("session-key-secret");
        user.setWeixinOpenid("openid-secret");

        String text = user.toString();

        assertFalse(text.contains("$2a$"), "toString 不应输出密码哈希值: " + text);
        assertFalse(text.contains("session-key-secret"), "toString 不应输出会话密钥值");
        assertFalse(text.contains("openid-secret"), "toString 不应输出 openid 值");
        assertTrue(text.contains("password=[PROTECTED]"));
        assertTrue(text.contains("sessionKey=[PROTECTED]"));
        assertTrue(text.contains("weixinOpenid=[PROTECTED]"));
    }
}