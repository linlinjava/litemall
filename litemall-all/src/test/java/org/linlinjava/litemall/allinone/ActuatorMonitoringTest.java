package org.linlinjava.litemall.allinone;

import io.micrometer.core.instrument.Timer;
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

import java.time.Duration;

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

    /**
     * Tomcat 线程池指标依赖 MBean 注册表（server.tomcat.mbeanregistry.enabled=true）才会产出
     * tomcat.threads.*；SLO 桶配置决定 http.server.requests 的直方图边界。此处锁定配置口径，
     * 真实抓取结果（tomcat_threads_busy_threads 等）由随机端口集成验证覆盖。
     */
    @Test
    public void tomcatMBeanRegistryAndHttpSloConfigured() {
        assertTrue(environment.getProperty("server.tomcat.mbeanregistry.enabled", Boolean.class, false),
                "需开启 Tomcat MBean 注册表才能产出 tomcat.threads.* 指标");
        String slo = environment.getProperty("management.metrics.distribution.slo.http.server.requests", "");
        assertTrue(slo.contains("50ms") && slo.contains("300ms") && slo.contains("5s"),
                "http.server.requests 应配置 SLO 分桶，实际：" + slo);
    }

    @Test
    public void prometheusScrapeEndpointExposed() {
        assertNotNull(context.getBean(PrometheusScrapeEndpoint.class),
                "prometheus 列入暴露清单，抓取端点应装配");
        assertTrue(environment.getProperty("management.endpoints.web.exposure.include", "")
                .contains("prometheus"), "暴露清单应含 prometheus");
    }

    /**
     * application.yml 中的 management.metrics.distribution.slo.http.server.requests 必须真实生效：
     * http.server.requests 的 Timer 要产出 Prometheus 直方图桶（运行监控据此计算 P95/P99）。
     */
    @Test
    public void httpServerRequestsExposeSloHistogramBuckets() {
        PrometheusMeterRegistry registry = context.getBean(PrometheusMeterRegistry.class);
        Timer.builder("http.server.requests")
                .tags("uri", "/actuator/health", "method", "GET", "status", "200", "outcome", "SUCCESS")
                .register(registry)
                .record(Duration.ofMillis(120));

        String scrape = registry.scrape();
        assertTrue(scrape.contains("http_server_requests_seconds_bucket"),
                "SLO 配置应使 http.server.requests 输出直方图桶");
        assertTrue(scrape.contains("le=\"0.05\""), "桶边界应包含 50ms");
        assertTrue(scrape.contains("le=\"0.3\""), "桶边界应包含 300ms");
        assertTrue(scrape.contains("le=\"5.0\""), "桶边界应包含 5s");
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