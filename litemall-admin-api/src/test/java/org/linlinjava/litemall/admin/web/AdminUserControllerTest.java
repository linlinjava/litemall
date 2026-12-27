package org.linlinjava.litemall.admin.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallUser;
import org.linlinjava.litemall.db.service.LitemallUserService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 会员编辑接口白名单契约：仅允许修改昵称/手机号/性别/会员等级/状态，
 * 密码、微信会话密钥、openid、用户名、删除标记等敏感字段一律不接受客户端写入，
 * 防止 Mass Assignment 越权（如篡改他人密码实现账号接管）。
 */
public class AdminUserControllerTest {

    private static class StubUserService extends LitemallUserService {
        LitemallUser captured;
        int affectedRows = 1;

        @Override
        public int updateById(LitemallUser user) {
            this.captured = user;
            return affectedRows;
        }
    }

    private AdminUserController controller;
    private StubUserService userService;

    @BeforeEach
    public void setUp() {
        controller = new AdminUserController();
        userService = new StubUserService();
        ReflectionTestUtils.setField(controller, "userService", userService);
    }

    @SuppressWarnings("unchecked")
    private static int errno(Object response) {
        return (Integer) ((Map<String, Object>) response).get("errno");
    }

    private static LitemallUser maliciousUser() {
        LitemallUser user = new LitemallUser();
        user.setId(7);
        user.setNickname("新昵称");
        user.setMobile("13800000000");
        user.setGender((byte) 1);
        user.setUserLevel((byte) 2);
        user.setStatus((byte) 0);
        // 以下为试图越权写入的敏感字段，均应被白名单丢弃
        user.setPassword("$2a$10$evil");
        user.setSessionKey("evil-session");
        user.setWeixinOpenid("evil-openid");
        user.setUsername("hijacked");
        user.setDeleted(true);
        return user;
    }

    @Test
    public void updateCopiesOnlyWhitelistedFields() {
        Object response = controller.userUpdate(maliciousUser());

        assertEquals(0, errno(response));
        LitemallUser captured = userService.captured;
        assertNotNull(captured, "应触发一次更新");
        assertEquals(Integer.valueOf(7), captured.getId());
        assertEquals("新昵称", captured.getNickname());
        assertEquals("13800000000", captured.getMobile());
        assertEquals(Byte.valueOf((byte) 1), captured.getGender());
        assertEquals(Byte.valueOf((byte) 2), captured.getUserLevel());
        assertEquals(Byte.valueOf((byte) 0), captured.getStatus());

        assertNull(captured.getPassword(), "密码不应被写入");
        assertNull(captured.getSessionKey(), "会话密钥不应被写入");
        assertNull(captured.getWeixinOpenid(), "openid 不应被写入");
        assertNull(captured.getUsername(), "用户名不应被写入");
        assertNull(captured.getDeleted(), "删除标记不应被写入");
    }

    @Test
    public void updateRequiresId() {
        LitemallUser user = new LitemallUser();
        user.setNickname("无 id");

        Object response = controller.userUpdate(user);

        assertEquals(401, errno(response));
        assertNull(userService.captured, "缺少 id 不应触发更新");
    }

    @Test
    public void updateFailureReturns505() {
        userService.affectedRows = 0;

        Object response = controller.userUpdate(maliciousUser());

        assertEquals(505, errno(response));
    }
}