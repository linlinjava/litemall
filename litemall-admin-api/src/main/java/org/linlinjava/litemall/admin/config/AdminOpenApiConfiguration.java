package org.linlinjava.litemall.admin.config;

import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 3 在线文档配置（springdoc）。
 * <p>
 * 项目启动后可通过地址 http://host:port/swagger-ui.html 查看在线文档，
 * 文档数据端点为 /v3/api-docs/admin。
 * <p>
 * 生产环境开关：springdoc.api-docs.enabled=false 且 springdoc.swagger-ui.enabled=false
 * 时数据端点与 UI 整体关闭（均返回 404），不暴露接口结构；开发环境默认开启。
 * deploy/docker 的生产配置模板已按生产口径关闭。
 */
@Configuration
public class AdminOpenApiConfiguration {

    /**
     * 文档元信息以分组级定制器附加，仅作用于 admin 分组自身：
     * 聚合部署（litemall-all）时管理端与小程序端分组共存于同一上下文，
     * 各自携带独立标题/描述，互不覆盖，也无需全局 OpenAPI Bean。
     */
    @Bean
    public GroupedOpenApi adminGroupedOpenApi() {
        return GroupedOpenApi.builder()
                .group("admin")
                .packagesToScan("org.linlinjava.litemall.admin.web")
                .addOpenApiCustomiser(openApi -> openApi.info(new Info()
                        .title("litemall-admin API")
                        .description("litemall管理后台API")
                        .version("1.0")
                        .contact(new Contact().name("litemall").url("https://github.com/linlinjava/litemall"))))
                .build();
    }
}