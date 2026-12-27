package org.linlinjava.litemall.db;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.linlinjava.litemall.db.testsupport.H2TestDatabase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 数据源配置装配：测试环境数据源必须被 H2 覆盖属性接管，
 * 防止集成测试误连外部 MySQL。
 */
@H2SpringBootTest
public class DbConfigTest {

    @Autowired
    private Environment environment;

    @Test
    public void datasourceIsOverriddenToH2() {
        assertEquals(H2TestDatabase.JDBC_URL, environment.getProperty("spring.datasource.druid.url"));
        assertEquals("org.h2.Driver", environment.getProperty("spring.datasource.druid.driver-class-name"));
    }
}