package org.linlinjava.litemall.allinone;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.linlinjava.litemall.db.testsupport.H2TestDatabase;
import org.springdoc.core.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

import java.util.Map;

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

    @Test
    public void openApiGroupsCoexistWithoutConflict() {
        Map<String, GroupedOpenApi> groups = context.getBeansOfType(GroupedOpenApi.class);
        assertEquals(2, groups.size(), "admin 与 wx 两个文档分组应同时装配");
        assertTrue(groups.containsKey("adminGroupedOpenApi"), "管理端文档分组应装配");
        assertTrue(groups.containsKey("wxGroupedOpenApi"), "小程序端文档分组应装配");
        assertEquals("admin", groups.get("adminGroupedOpenApi").getGroup());
        assertEquals("wx", groups.get("wxGroupedOpenApi").getGroup());

        // 元信息经分组级定制器附加：聚合部署时两侧标题独立，互不覆盖
        OpenAPI adminDoc = new OpenAPI();
        groups.get("adminGroupedOpenApi").getOpenApiCustomisers()
                .forEach(customiser -> customiser.customise(adminDoc));
        assertEquals("litemall-admin API", adminDoc.getInfo().getTitle());

        OpenAPI wxDoc = new OpenAPI();
        groups.get("wxGroupedOpenApi").getOpenApiCustomisers()
                .forEach(customiser -> customiser.customise(wxDoc));
        assertEquals("litemall-wx API", wxDoc.getInfo().getTitle());
    }
}