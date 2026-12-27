package org.linlinjava.litemall.wx.config;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.springdoc.core.GroupedOpenApi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 小程序端 OpenAPI 文档配置契约：分组名与扫描包决定 /v3/api-docs/wx 的内容边界，
 * 元信息决定文档标题展示。生产开关由 springdoc 标准属性控制（见 application.yml），
 * 不在本配置类内做条件装配。
 */
public class WxOpenApiConfigurationTest {

    private final WxOpenApiConfiguration configuration = new WxOpenApiConfiguration();

    @Test
    public void wxGroupScansWxWebPackage() {
        GroupedOpenApi group = configuration.wxGroupedOpenApi();

        assertEquals("wx", group.getGroup(), "文档分组名应为 wx");
        assertTrue(group.getPackagesToScan().contains("org.linlinjava.litemall.wx.web"),
                "文档应仅扫描小程序端控制器包");
    }

    @Test
    public void groupCustomiserSetsWxApiInfo() {
        GroupedOpenApi group = configuration.wxGroupedOpenApi();

        OpenAPI openApi = new OpenAPI();
        group.getOpenApiCustomisers().forEach(customiser -> customiser.customise(openApi));

        assertNotNull(openApi.getInfo());
        assertEquals("litemall-wx API", openApi.getInfo().getTitle());
        assertEquals("1.0", openApi.getInfo().getVersion());
        assertNotNull(openApi.getInfo().getContact());
    }
}