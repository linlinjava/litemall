package org.linlinjava.litemall.wx.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import springfox.documentation.spring.web.plugins.WebMvcRequestHandlerProvider;
import springfox.documentation.spring.web.readers.operation.HandlerMethodResolver;

import java.util.ArrayList;
import java.util.List;

/**
 * 兼容 Springfox 2.9.2 与 Spring Boot 2.7 Actuator。
 * <p>
 * Actuator 的 WebMvcEndpointHandlerMapping 使用 PathPatternParser，其 RequestMappingInfo
 * 的 patternsCondition 为 null；Springfox 2.9.2 的 Orderings.byPatternsCondition 会对此抛 NPE，
 * 导致 documentationPluginsBootstrapper 启动失败。此处替换 Springfox 自带的
 * WebMvcRequestHandlerProvider，仅收集基于 AntPathMatcher 的映射。
 */
@Configuration
public class SpringfoxActuatorCompatibilityConfig {

    @Bean
    public static BeanFactoryPostProcessor springfoxProviderRemoval() {
        return beanFactory -> {
            if (beanFactory instanceof BeanDefinitionRegistry) {
                BeanDefinitionRegistry registry = (BeanDefinitionRegistry) beanFactory;
                if (registry.containsBeanDefinition("webMvcRequestHandlerProvider")) {
                    registry.removeBeanDefinition("webMvcRequestHandlerProvider");
                }
            }
        };
    }

    @Bean
    @Primary
    public WebMvcRequestHandlerProvider compatibleWebMvcRequestHandlerProvider(
            HandlerMethodResolver methodResolver,
            List<RequestMappingInfoHandlerMapping> handlerMappings) {
        List<RequestMappingInfoHandlerMapping> compatible = new ArrayList<>();
        for (RequestMappingInfoHandlerMapping mapping : handlerMappings) {
            boolean antPatternBased = mapping.getHandlerMethods().keySet().stream()
                    .anyMatch(info -> info.getPatternsCondition() != null);
            if (antPatternBased) {
                compatible.add(mapping);
            }
        }
        return new WebMvcRequestHandlerProvider(methodResolver, compatible);
    }
}
