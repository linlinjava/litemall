package org.linlinjava.litemall.db.testsupport;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 基于 H2 内存库的 Spring Boot 集成测试组合注解。
 * <p>
 * 等价于 {@code @SpringBootTest}，但将数据源切换为 H2（MySQL 兼容模式），
 * 并在上下文加载前初始化真实 schema 与种子数据：
 * <ul>
 *   <li>关闭 SQL 防火墙过滤器：WallFilter 按 MySQL 方言校验，不适用于 H2 连接；</li>
 *   <li>分页方言切换为 h2；校验语句改为 H2 兼容写法。</li>
 * </ul>
 * 被测应用装配（MyBatis、Druid 连接池、业务服务）与生产完全一致，仅数据库替换。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest(properties = {
        "spring.datasource.druid.url=" + H2TestDatabase.JDBC_URL,
        "spring.datasource.druid.driver-class-name=org.h2.Driver",
        "spring.datasource.druid.username=sa",
        "spring.datasource.druid.password=",
        "spring.datasource.druid.filter.wall.enabled=false",
        "spring.datasource.druid.validation-query=SELECT 1",
        "pagehelper.helper-dialect=h2",
        // 与生产 application.yml 保持一致：pagehelper 旧版自动装配与 MyBatis 存在循环依赖，
        // Boot 2.6+ 默认禁止循环引用，需显式开启宽松模式
        "spring.main.allow-circular-references=true"
})
@ExtendWith(H2DatabaseExtension.class)
public @interface H2SpringBootTest {
}