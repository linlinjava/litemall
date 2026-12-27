package org.linlinjava.litemall.admin.config;

import com.github.xiaoymin.swaggerbootstrapui.annotations.EnableSwaggerBootstrapUI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import springfox.documentation.builders.ApiInfoBuilder;
import springfox.documentation.builders.PathSelectors;
import springfox.documentation.builders.RequestHandlerSelectors;
import springfox.documentation.service.ApiInfo;
import springfox.documentation.spi.DocumentationType;
import springfox.documentation.spring.web.plugins.Docket;
import springfox.documentation.spring.web.plugins.WebMvcRequestHandlerProvider;
import springfox.documentation.swagger2.annotations.EnableSwagger2;

import java.lang.reflect.Field;
import java.util.List;

/**
 * swagger在线文档配置<br>
 * 项目启动后可通过地址：http://host:ip/swagger-ui.html 查看在线文档
 *
 * @author enilu
 * @version 2018-07-24
 */

@Configuration
@EnableSwagger2
@EnableSwaggerBootstrapUI
// 生产环境开关：swagger.production=true 时整个 Swagger 配置（含 @EnableSwagger2 与文档 UI）不装配，
// 生产环境不暴露 API 文档面；开发环境保持 false。
@ConditionalOnProperty(name = "swagger.production", havingValue = "false", matchIfMissing = true)
public class AdminSwagger2Configuration {

    @Value("${swagger.production:false}")
    private boolean production;

    @Bean
    public Docket adminDocket() {

        return new Docket(DocumentationType.SWAGGER_2)
                .groupName("admin")
                .enable(!production)
                .apiInfo(adminApiInfo())
                .select()
                .apis(RequestHandlerSelectors.basePackage("org.linlinjava.litemall.admin.web"))
                .paths(PathSelectors.any())
                .build();
    }

    private ApiInfo adminApiInfo() {
        return new ApiInfoBuilder()
                .title("litemall-admin API")
                .description("litemall管理后台API")
                .termsOfServiceUrl("https://github.com/linlinjava/litemall")
                .contact("https://github.com/linlinjava/litemall")
                .version("1.0")
                .build();
    }

    /**
     * springfox 2.9.2 与 Boot 2.6+ actuator 的兼容处理：
     * actuator 端点映射（WebMvcEndpointHandlerMapping）恒以 PathPatternParser 构建请求映射，
     * 其 patternsCondition 为 null；springfox 启动时会把全部 RequestMappingInfoHandlerMapping
     * （含 actuator）按 patternsCondition 排序，触发空指针导致应用启动失败。
     * 此处将使用 PathPatternParser 的映射从 springfox 的处理器列表中移除，
     * 仅保留 springfox 可处理的 Ant 风格映射；API 文档内容不受影响。
     */
    @Bean
    @SuppressWarnings("unchecked")
    public static BeanPostProcessor adminSpringfoxHandlerProviderCompatProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof WebMvcRequestHandlerProvider) {
                    Field field = ReflectionUtils.findField(bean.getClass(), "handlerMappings");
                    ReflectionUtils.makeAccessible(field);
                    try {
                        List<RequestMappingInfoHandlerMapping> mappings =
                                (List<RequestMappingInfoHandlerMapping>) field.get(bean);
                        mappings.removeIf(mapping -> mapping.getPatternParser() != null);
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException("调整 springfox 处理器映射失败", e);
                    }
                }
                return bean;
            }
        };
    }
}
