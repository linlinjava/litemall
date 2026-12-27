package org.linlinjava.litemall.admin.config;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.springdoc.core.GroupedOpenApi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理端 OpenAPI 文档配置契约：分组名与扫描包决定 /v3/api-docs/admin 的内容边界，
 * 元信息决定文档标题展示。生产开关由 springdoc 标准属性控制（见 application.yml），
 * 不在本配置类内做条件装配。
 */
public class AdminOpenApiConfigurationTest {

    private final AdminOpenApiConfiguration configuration = new AdminOpenApiConfiguration();

    @Test
    public void adminGroupScansAdminWebPackage() {
        GroupedOpenApi group = configuration.adminGroupedOpenApi();

        assertEquals("admin", group.getGroup(), "文档分组名应为 admin");
        assertTrue(group.getPackagesToScan().contains("org.linlinjava.litemall.admin.web"),
                "文档应仅扫描管理端控制器包");
    }

    @Test
    public void groupCustomiserSetsAdminApiInfo() {
        GroupedOpenApi group = configuration.adminGroupedOpenApi();

        OpenAPI openApi = new OpenAPI();
        group.getOpenApiCustomisers().forEach(customiser -> customiser.customise(openApi));

        assertNotNull(openApi.getInfo());
        assertEquals("litemall-admin API", openApi.getInfo().getTitle());
        assertEquals("1.0", openApi.getInfo().getVersion());
        assertNotNull(openApi.getInfo().getContact());
    }
}