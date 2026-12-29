package org.linlinjava.litemall.allinone;

import io.micrometer.prometheus.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.env.EnvironmentEndpoint;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.metrics.export.prometheus.PrometheusScrapeEndpoint;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 监控端点契约：验证 micrometer-prometheus 装配与 actuator 最小暴露口径。
 * <p>
 * Spring Boot Test 默认禁用 metrics 外部导出（test 属性源置
 * management.metrics.export.defaults.enabled=false），此处显式开启 prometheus
 * 导出以还原生产装配。断言聚焦自动配置与暴露决策本身：
 * Prometheus 注册器产出带服务标签的指标文本、prometheus 与 health 端点装配、
 * 未列入暴露清单的 env 端点不装配（防止内部配置经管理端点泄露）。
 */
@H2SpringBootTest
@TestPropertySource(properties = "management.metrics.export.prometheus.enabled=true")
public class ActuatorMonitoringTest {

    @Autowired
    private ApplicationContext context;
    @Autowired
    private Environment environment;

    @Test
    public void prometheusRegistryProducesTaggedMetrics() {
        PrometheusMeterRegistry registry = context.getBean(PrometheusMeterRegistry.class);
        String scrape = registry.scrape();
        assertTrue(scrape.contains("jvm_memory_used_bytes"), "应输出 JVM 内存指标");
        assertTrue(scrape.contains("# TYPE"), "应为 Prometheus 文本 exposition 格式");
        assertTrue(scrape.contains("application=\"litemall\""), "应携带服务来源公共标签");
    }

    @Test
    public void prometheusScrapeEndpointExposed() {
        assertNotNull(context.getBean(PrometheusScrapeEndpoint.class),
                "prometheus 列入暴露清单，抓取端点应装配");
        assertTrue(environment.getProperty("management.endpoints.web.exposure.include", "")
                .contains("prometheus"), "暴露清单应含 prometheus");
    }

    @Test
    public void healthEndpointExposed() {
        assertNotNull(context.getBean(HealthEndpoint.class), "health 探活端点应装配");
    }

    @Test
    public void nonExposedEndpointNotWired() {
        // env 端点含环境变量与配置属性，不在暴露清单内，不应装配
        assertThrows(NoSuchBeanDefinitionException.class,
                () -> context.getBean(EnvironmentEndpoint.class),
                "未暴露的 env 端点不应装配");
    }
}