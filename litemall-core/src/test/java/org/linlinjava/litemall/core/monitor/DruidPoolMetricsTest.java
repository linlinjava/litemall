package org.linlinjava.litemall.core.monitor;

import com.alibaba.druid.pool.DruidDataSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Druid 连接池指标绑定测试：指标名与取值、name tag 口径、重复 bind 去重、
 * 注册表/数据源缺失降级，以及 Spring 构造路径（ObjectProvider）的装配。
 */
public class DruidPoolMetricsTest {

    private SimpleMeterRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new SimpleMeterRegistry();
    }

    @Test
    public void bindsPoolGaugesFromRealDataSource() {
        DruidDataSource dataSource = new DruidDataSource();
        dataSource.setName("master");
        dataSource.setMaxActive(50);
        dataSource.setMinIdle(10);

        new DruidPoolMetrics(registry, Collections.singletonList(dataSource));

        assertEquals(0d, gauge(DruidPoolMetrics.ACTIVE, "master"), 0.0001);
        assertEquals(0d, gauge(DruidPoolMetrics.IDLE, "master"), 0.0001);
        assertEquals(50d, gauge(DruidPoolMetrics.MAX, "master"), 0.0001);
        assertEquals(10d, gauge(DruidPoolMetrics.MIN, "master"), 0.0001);
        assertEquals(0d, gauge(DruidPoolMetrics.WAIT_THREADS, "master"), 0.0001);
    }

    @Test
    public void readsLiveCountsFromDataSource() {
        DruidDataSource dataSource = mock(DruidDataSource.class);
        when(dataSource.getName()).thenReturn("mock-pool");
        when(dataSource.getActiveCount()).thenReturn(7);
        when(dataSource.getPoolingCount()).thenReturn(3);
        when(dataSource.getMaxActive()).thenReturn(20);
        when(dataSource.getMinIdle()).thenReturn(5);
        when(dataSource.getWaitThreadCount()).thenReturn(2);

        new DruidPoolMetrics(registry, Collections.singletonList(dataSource));

        assertEquals(7d, gauge(DruidPoolMetrics.ACTIVE, "mock-pool"), 0.0001);
        assertEquals(3d, gauge(DruidPoolMetrics.IDLE, "mock-pool"), 0.0001);
        assertEquals(20d, gauge(DruidPoolMetrics.MAX, "mock-pool"), 0.0001);
        assertEquals(5d, gauge(DruidPoolMetrics.MIN, "mock-pool"), 0.0001);
        assertEquals(2d, gauge(DruidPoolMetrics.WAIT_THREADS, "mock-pool"), 0.0001);
    }

    @Test
    public void fallsBackToDefaultNameAndDisambiguatesDuplicateNames() {
        // 真实 DruidDataSource 会自造 "DataSource-xxx" 名称；此处用 mock 覆盖名称为空/空白的分支
        DruidDataSource first = mock(DruidDataSource.class);
        DruidDataSource second = mock(DruidDataSource.class);
        DruidDataSource third = mock(DruidDataSource.class);
        when(first.getName()).thenReturn(null);
        when(second.getName()).thenReturn("");
        when(third.getName()).thenReturn("   ");

        new DruidPoolMetrics(registry, Arrays.asList(first, second, third));

        assertEquals(3, registry.find(DruidPoolMetrics.ACTIVE).gauges().size(),
                "同名连接池应各自保留一条指标，不能被 Micrometer 静默忽略");
        assertNotNull(findGauge(DruidPoolMetrics.ACTIVE, "druid"));
        assertNotNull(findGauge(DruidPoolMetrics.ACTIVE, "druid-2"));
        assertNotNull(findGauge(DruidPoolMetrics.ACTIVE, "druid-3"));
    }

    @Test
    public void realDataSourceKeepsItsOwnNameTag() {
        DruidDataSource dataSource = new DruidDataSource();
        assertNotNull(dataSource.getName(), "Druid 默认会自造连接池名");

        new DruidPoolMetrics(registry, Collections.singletonList(dataSource));

        assertNotNull(findGauge(DruidPoolMetrics.MAX, dataSource.getName()));
    }

    @Test
    public void repeatedBindDoesNotDuplicateMeters() {
        DruidDataSource dataSource = new DruidDataSource();
        dataSource.setName("master");
        DruidPoolMetrics metrics = new DruidPoolMetrics(registry, Collections.singletonList(dataSource));

        metrics.bind();
        metrics.bind();

        for (String name : new String[]{DruidPoolMetrics.ACTIVE, DruidPoolMetrics.IDLE,
                DruidPoolMetrics.MAX, DruidPoolMetrics.MIN, DruidPoolMetrics.WAIT_THREADS}) {
            assertEquals(1, registry.find(name).gauges().size(), name);
        }
    }

    @Test
    public void missingRegistryOrDataSourcesIsNoOp() {
        DruidDataSource dataSource = new DruidDataSource();
        dataSource.setName("master");

        new DruidPoolMetrics((MeterRegistry) null, Collections.singletonList(dataSource)).bind();
        new DruidPoolMetrics(registry, null).bind();
        new DruidPoolMetrics(registry, Collections.<DruidDataSource>emptyList()).bind();
        new DruidPoolMetrics((MeterRegistry) null, null).bind();

        assertEquals(0, registry.find(DruidPoolMetrics.ACTIVE).gauges().size(),
                "没有数据源时不应注册任何连接池指标");
    }

    @Test
    public void springConstructorBindsFromBeanFactoryProviders() {
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("meterRegistry", registry);
        DruidDataSource dataSource = new DruidDataSource();
        dataSource.setName("from-spring");
        dataSource.setMaxActive(30);
        beanFactory.addBean("dataSource", dataSource);

        DruidPoolMetrics metrics = new DruidPoolMetrics(
                beanFactory.getBeanProvider(MeterRegistry.class),
                beanFactory.getBeanProvider(DruidDataSource.class));

        assertEquals(30d, gauge(DruidPoolMetrics.MAX, "from-spring"), 0.0001);
        assertNotNull(metrics);

        // 容器里既没有注册表也没有数据源时，构造与 bind 都不应抛异常
        StaticListableBeanFactory empty = new StaticListableBeanFactory();
        DruidPoolMetrics emptyMetrics = new DruidPoolMetrics(
                empty.getBeanProvider(MeterRegistry.class),
                empty.getBeanProvider(DruidDataSource.class));
        emptyMetrics.bind();
        assertNotNull(emptyMetrics);
    }

    private double gauge(String name, String poolName) {
        Gauge gauge = findGauge(name, poolName);
        assertNotNull(gauge, name + " name=" + poolName);
        return gauge.value();
    }

    private Gauge findGauge(String name, String poolName) {
        return registry.find(name).tag("name", poolName).gauge();
    }
}
