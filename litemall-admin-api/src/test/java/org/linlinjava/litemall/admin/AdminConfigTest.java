package org.linlinjava.litemall.admin;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.linlinjava.litemall.db.testsupport.H2TestDatabase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 管理端装配冒烟：完整 Spring 上下文（Shiro、控制器、服务、DB）启动成功，
 * 跨模块配置（core/db/admin）正确合并。
 */
@H2SpringBootTest
public class AdminConfigTest {

    @Autowired
    private Environment environment;

    @Test
    public void contextLoadsAndConfigsMerged() {
        assertNotNull(environment.getProperty("litemall.express.appId"),
                "application-core.yml 配置应被加载");
        assertEquals(H2TestDatabase.JDBC_URL, environment.getProperty("spring.datasource.druid.url"),
                "数据源应被测试属性接管");
    }
}