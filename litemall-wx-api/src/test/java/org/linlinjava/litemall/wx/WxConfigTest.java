package org.linlinjava.litemall.wx;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.linlinjava.litemall.db.testsupport.H2TestDatabase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 小程序端装配冒烟：完整 Spring 上下文启动成功，wx 配置正确加载。
 */
@H2SpringBootTest
public class WxConfigTest {

    @Autowired
    private Environment environment;

    @Test
    public void contextLoadsAndWxConfigPresent() {
        assertNotNull(environment.getProperty("litemall.wx.app-id"),
                "application-wx.yml 的小程序配置应被加载");
        assertNotNull(environment.getProperty("litemall.wx.notify-url"),
                "支付回调地址配置应被加载");
        assertEquals(H2TestDatabase.JDBC_URL, environment.getProperty("spring.datasource.druid.url"),
                "数据源应被测试属性接管");
    }
}