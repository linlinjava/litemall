package org.linlinjava.litemall.db.testsupport;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * 在测试类实例化与 Spring 上下文加载之前完成 H2 内存库初始化，
 * 保证依赖数据库的启动期组件（系统配置加载等）能读到种子数据。
 */
public class H2DatabaseExtension implements BeforeAllCallback {

    @Override
    public void beforeAll(ExtensionContext context) {
        H2TestDatabase.initialize();
    }
}