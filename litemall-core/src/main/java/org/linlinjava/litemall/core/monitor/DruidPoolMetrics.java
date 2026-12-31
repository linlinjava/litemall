package org.linlinjava.litemall.core.monitor;

import com.alibaba.druid.pool.DruidDataSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Druid 连接池指标绑定器：把连接池水位暴露到 Micrometer（/actuator/prometheus 与运行监控接口）。
 *
 * <p>指标清单（每个 gauge 带 {@code name} tag 标识连接池）：
 * <pre>
 * jdbc.connections.active   ← DruidDataSource.getActiveCount()
 * jdbc.connections.idle     ← DruidDataSource.getPoolingCount()
 * jdbc.connections.max      ← DruidDataSource.getMaxActive()
 * jdbc.connections.min      ← DruidDataSource.getMinIdle()
 * druid.pool.wait_threads   ← DruidDataSource.getWaitThreadCount()
 * </pre>
 *
 * <p>设计约定：
 * <ul>
 * <li>Gauge 强引用住 DruidDataSource，避免弱引用被 GC 后指标变 NaN；</li>
 * <li>MeterRegistry 或数据源缺失时安全 no-op（如 core 模块轻量单测），不抛异常；</li>
 * <li>同一实例内按「池名 + 指标名」去重，重复调用 {@link #bind()} 不会重复注册；</li>
 * <li>只读 getter，不触发连接池 init，构造期绑定不会提前建连。</li>
 * </ul>
 */
@Component
public class DruidPoolMetrics {

    static final String ACTIVE = "jdbc.connections.active";
    static final String IDLE = "jdbc.connections.idle";
    static final String MAX = "jdbc.connections.max";
    static final String MIN = "jdbc.connections.min";
    static final String WAIT_THREADS = "druid.pool.wait_threads";

    private static final String TAG_NAME = "name";
    private static final String DEFAULT_POOL_NAME = "druid";

    private final MeterRegistry registry;
    private final List<DruidDataSource> dataSources;
    /** 已绑定的「池名 + 指标名」，避免重复 bind 同一 meter */
    private final Set<String> bound = new HashSet<String>();

    /** Spring 构造：注册表或数据源缺失时降级为 no-op */
    @Autowired
    public DruidPoolMetrics(ObjectProvider<MeterRegistry> registryProvider,
                            ObjectProvider<DruidDataSource> dataSourceProvider) {
        this(registryProvider == null ? null : registryProvider.getIfAvailable(),
                collect(dataSourceProvider));
    }

    /** 供单测显式注入注册表与连接池（构造即绑定，无需容器） */
    public DruidPoolMetrics(MeterRegistry registry, Collection<DruidDataSource> pools) {
        this.registry = registry;
        this.dataSources = pools == null
                ? Collections.<DruidDataSource>emptyList()
                : new ArrayList<DruidDataSource>(pools);
        bind();
    }

    /** 容器初始化后兜底绑定（幂等：已绑定的池名+指标名会跳过） */
    @PostConstruct
    public void bind() {
        if (registry == null || dataSources.isEmpty()) {
            return;
        }
        Set<String> usedNames = new HashSet<String>();
        for (DruidDataSource dataSource : dataSources) {
            if (dataSource == null) {
                continue;
            }
            String poolName = uniqueName(poolName(dataSource), usedNames);
            bindPool(registry, dataSource, poolName, bound);
        }
    }

    private static void bindPool(MeterRegistry registry, DruidDataSource dataSource,
                                 String poolName, Set<String> bound) {
        gauge(registry, dataSource, poolName, bound, ACTIVE, DruidDataSource::getActiveCount);
        gauge(registry, dataSource, poolName, bound, IDLE, DruidDataSource::getPoolingCount);
        gauge(registry, dataSource, poolName, bound, MAX, DruidDataSource::getMaxActive);
        gauge(registry, dataSource, poolName, bound, MIN, DruidDataSource::getMinIdle);
        gauge(registry, dataSource, poolName, bound, WAIT_THREADS, DruidDataSource::getWaitThreadCount);
    }

    private static void gauge(MeterRegistry registry, DruidDataSource dataSource, String poolName,
                              Set<String> bound, String metric, ToDoubleFunction<DruidDataSource> value) {
        String key = poolName + '\u0000' + metric;
        if (!bound.add(key)) {
            return;
        }
        // strongReference(true)：Gauge 默认弱引用目标对象，连接池被 GC 后指标会变 NaN
        Gauge.builder(metric, dataSource, value)
                .strongReference(true)
                .tag(TAG_NAME, poolName)
                .register(registry);
    }

    private static String poolName(DruidDataSource dataSource) {
        String name = dataSource.getName();
        if (name == null || name.trim().isEmpty()) {
            return DEFAULT_POOL_NAME;
        }
        return name.trim();
    }

    /** 多个数据源同名时追加序号，避免 name tag 冲突导致后注册的池被 Micrometer 忽略 */
    private static String uniqueName(String base, Set<String> usedNames) {
        if (usedNames.add(base)) {
            return base;
        }
        int index = 2;
        while (!usedNames.add(base + '-' + index)) {
            index++;
        }
        return base + '-' + index;
    }

    private static List<DruidDataSource> collect(ObjectProvider<DruidDataSource> provider) {
        if (provider == null) {
            return Collections.emptyList();
        }
        List<DruidDataSource> list = new ArrayList<DruidDataSource>();
        for (DruidDataSource dataSource : provider) {
            if (dataSource != null) {
                list.add(dataSource);
            }
        }
        return list;
    }
}
