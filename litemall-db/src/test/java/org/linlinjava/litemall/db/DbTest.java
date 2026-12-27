package org.linlinjava.litemall.db;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DB 模块装配冒烟：Spring 上下文完整启动，MyBatis Mapper 与业务服务正常装配。
 */
@H2SpringBootTest
public class DbTest {

    @Autowired
    private ApplicationContext context;

    @Test
    public void contextLoadsWithMappersAndServices() {
        assertTrue(context.containsBean("litemallOrderService"));
        assertTrue(context.containsBean("litemallOrderMapper"));
        assertTrue(context.containsBean("statMapper"));
    }
}