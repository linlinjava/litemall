package org.linlinjava.litemall.allinone;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.linlinjava.litemall.db.testsupport.H2TestDatabase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 聚合部署装配冒烟：管理端与小程序端共存于同一上下文（生产 all-in-one 形态），
 * 验证两套 API 的 Bean 装配与配置合并无冲突。
 */
@H2SpringBootTest
public class AllinoneConfigTest {

    @Autowired
    private Environment environment;
    @Autowired
    private ApplicationContext context;

    @Test
    public void contextLoadsBothAdminAndWx() {
        assertNotNull(environment.getProperty("litemall.wx.app-id"));
        assertNotNull(environment.getProperty("litemall.express.appId"));
        assertEquals(H2TestDatabase.JDBC_URL, environment.getProperty("spring.datasource.druid.url"));
        assertTrue(context.containsBean("adminOrderService"), "管理端服务应装配");
        assertTrue(context.containsBean("wxOrderService"), "小程序端服务应装配");
    }
}