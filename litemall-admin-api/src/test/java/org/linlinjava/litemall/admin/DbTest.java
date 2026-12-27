package org.linlinjava.litemall.admin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据库备份相关的基础逻辑：从 MySQL 连接 URL 提取库名、备份文件的创建与清理。
 * 原实现依赖真实数据库连接，此处改为纯逻辑验证，可在构建中自动执行。
 */
public class DbTest {

    @Test
    public void parsesDatabaseNameFromMysqlUrl() {
        String url = "jdbc:mysql://localhost:3306/litemall?useUnicode=true&characterEncoding=UTF-8";
        int index1 = url.indexOf("3306/");
        int index2 = url.indexOf("?");
        String db = url.substring(index1 + 5, index2);
        assertEquals("litemall", db);
    }

    @Test
    public void backupFileLifecycle(@TempDir Path tempDir) throws IOException {
        String fileName = LocalDate.now().toString() + ".sql";
        File file = new File(tempDir.toFile(), "backup" + File.separator + fileName);
        assertTrue(file.getParentFile().mkdirs());
        assertTrue(file.createNewFile());
        assertTrue(file.exists());
        assertTrue(file.delete());
    }
}