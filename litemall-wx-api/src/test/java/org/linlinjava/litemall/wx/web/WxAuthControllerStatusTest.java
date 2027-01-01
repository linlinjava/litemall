package org.linlinjava.litemall.wx.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.security.LoginGuard;
import org.linlinjava.litemall.core.util.bcrypt.BCryptPasswordEncoder;
import org.linlinjava.litemall.db.domain.LitemallUser;
import org.linlinjava.litemall.db.service.LitemallUserService;
import org.linlinjava.litemall.wx.annotation.support.LoginUserHandlerMethodArgumentResolver;
import org.linlinjava.litemall.wx.service.UserTokenManager;
import org.linlinjava.litemall.wx.util.JwtHelper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.ServletWebRequest;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * CWE-863 回归测试：用户状态（0 可用 / 1 禁用 / 2 注销）必须在登录和令牌解析时生效。
 */
public class WxAuthControllerStatusTest {
    private static class StubUserService extends LitemallUserService {
        LitemallUser user;

        @Override
        public List<LitemallUser> queryByUsername(String username) {
            return user == null ? Collections.emptyList() : Collections.singletonList(user);
        }

        @Override
        public LitemallUser findById(Integer id) {
            return user;
        }

        @Override
        public int updateById(LitemallUser u) {
            return 1;
        }
    }

    private static final String PASSWORD = "user123456";

    private WxAuthController controller;
    private StubUserService userService;
    private LoginUserHandlerMethodArgumentResolver resolver;
    private MockHttpServletRequest request;

    @BeforeEach
    public void setUp() {
        JwtHelper.configure("test-jwt-secret-longer-than-32-characters");
        userService = new StubUserService();
        controller = new WxAuthController();
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "loginGuard", new LoginGuard());
        resolver = new LoginUserHandlerMethodArgumentResolver(userService);
        request = new MockHttpServletRequest();

        LitemallUser user = new LitemallUser();
        user.setId(1);
        user.setUsername("user123");
        user.setPassword(new BCryptPasswordEncoder().encode(PASSWORD));
        user.setStatus(LitemallUserService.STATUS_ACTIVE);
        user.setDeleted(false);
        userService.user = user;
    }

    @SuppressWarnings("unchecked")
    private static int errno(Object response) {
        return (Integer) ((Map<String, Object>) response).get("errno");
    }

    @Test
    public void activeUserCanLogin() {
        Object response = controller.login("{\"username\":\"user123\",\"password\":\"" + PASSWORD + "\"}", request);
        assertEquals(0, errno(response));
    }

    @Test
    public void disabledUserCannotLogin() {
        userService.user.setStatus((byte) 1);
        Object response = controller.login("{\"username\":\"user123\",\"password\":\"" + PASSWORD + "\"}", request);
        assertEquals(700, errno(response));
    }

    @Test
    public void closedUserCannotLogin() {
        userService.user.setStatus((byte) 2);
        Object response = controller.login("{\"username\":\"user123\",\"password\":\"" + PASSWORD + "\"}", request);
        assertEquals(700, errno(response));
    }

    @Test
    public void existingTokenIsRejectedAfterUserDisabled() throws Exception {
        String token = UserTokenManager.generateToken(1);
        request.addHeader(LoginUserHandlerMethodArgumentResolver.LOGIN_TOKEN_KEY, token);
        assertEquals(1, resolver.resolveArgument(null, null, new ServletWebRequest(request), null));

        userService.user.setStatus((byte) 1);
        assertNull(resolver.resolveArgument(null, null, new ServletWebRequest(request), null));
    }
}
