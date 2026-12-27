package org.linlinjava.litemall.db.testsupport;

import org.h2.tools.RunScript;
import org.springframework.util.StreamUtils;

import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 自动化集成测试的 H2 内存数据库支持。
 * <p>
 * 以 MySQL 兼容模式直接加载项目真实的建表脚本与种子数据（classpath:sql/，
 * 由 litemall-db 的测试资源提供），使 DB 相关测试无需外部 MySQL 即可运行，
 * 且测试 schema 与生产始终保持同一份来源。
 * <p>
 * MySQL 导出脚本与 H2 存在少量方言差异，加载前做确定性机械转换：
 * <ul>
 *   <li>索引名加表名前缀：MySQL 索引名按表隔离，H2 索引名在 schema 内全局唯一；</li>
 *   <li>还原 MySQL 字符串字面量的反斜杠转义（H2 默认不识别）；</li>
 *   <li>剥离 H2 不识别的存储子句：USING BTREE、ROW_FORMAT、COLLATE；</li>
 *   <li>跳过 LOCK TABLES / UNLOCK TABLES（MySQL 导出产物，H2 无对应语法）。</li>
 * </ul>
 * 连接 URL 中 NON_KEYWORDS=DAY,VALUE 放开统计 SQL 使用的别名关键字。
 * <p>
 * 脚本每张表均以 DROP TABLE IF EXISTS 开头，重复执行即完整重置数据，
 * 因此每个测试类启动前调用 {@link #initialize()} 可获得相互隔离的干净数据。
 */
public final class H2TestDatabase {

    /**
     * 共享内存库 URL：DB_CLOSE_DELAY=-1 使库在 JVM 存活期间不因连接关闭而销毁，
     * Spring 连接池与初始化器得以访问同一个库。
     */
    public static final String JDBC_URL =
            "jdbc:h2:mem:litemall_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=DAY,VALUE;DB_CLOSE_DELAY=-1";

    private static final Pattern CREATE_TABLE = Pattern.compile("CREATE TABLE (?:IF NOT EXISTS )?`(\\w+)`");
    private static final Pattern KEY_DEF = Pattern.compile("^(\\s*(?:UNIQUE )?KEY\\s+)`(\\w+)`");

    private H2TestDatabase() {
    }

    /**
     * 加载（或重置）共享内存测试数据库。可重复调用，每次调用后数据恢复为种子状态。
     */
    public static synchronized void initialize() {
        initialize(JDBC_URL);
    }

    /**
     * 在指定 JDBC URL 的 H2 库上加载真实 schema 与种子数据。
     * 供需要独立库实例的场景使用（如文件库冒烟验证），转换规则与共享内存库完全一致。
     */
    public static synchronized void initialize(String jdbcUrl) {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, "sa", "")) {
            for (String script : new String[]{"/sql/litemall_table.sql", "/sql/litemall_data.sql"}) {
                String sql = readScript(script);
                try (Reader reader = new StringReader(convert(sql))) {
                    RunScript.execute(conn, reader);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("H2 测试数据库初始化失败", e);
        }
    }

    private static String readScript(String path) throws Exception {
        try (InputStream in = H2TestDatabase.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("测试 SQL 脚本缺失: " + path);
            }
            return StreamUtils.copyToString(in, StandardCharsets.UTF_8);
        }
    }

    private static String convert(String sql) {
        sql = unescapeMySqlStringLiterals(sql);
        StringBuilder sb = new StringBuilder();
        String table = null;
        for (String line : sql.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("LOCK TABLES") || trimmed.startsWith("UNLOCK TABLES")) {
                continue;
            }
            Matcher ct = CREATE_TABLE.matcher(line);
            if (ct.find()) {
                table = ct.group(1);
            }
            Matcher km = KEY_DEF.matcher(line);
            if (table != null && km.find()) {
                line = km.group(1) + "`" + table + "_" + km.group(2) + "`" + line.substring(km.end());
            }
            sb.append(line).append('\n');
        }
        return sb.toString()
                .replaceAll("\\s+USING BTREE", "")
                .replaceAll("\\s*ROW_FORMAT=\\w+", "")
                .replaceAll("\\s+COLLATE[= ]\\w+", "");
    }

    /**
     * MySQL 字符串字面量支持反斜杠转义（如 JSON 规格中的 \"、富文本中的 \n），
     * H2 默认按标准 SQL 将反斜杠视为普通字符，加载前需还原为真实字符，
     * 否则种子数据会携带字面反斜杠导致 JSON 反序列化等失败。
     */
    private static String unescapeMySqlStringLiterals(String sql) {
        StringBuilder sb = new StringBuilder(sql.length());
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\\' && i + 1 < sql.length()) {
                char next = sql.charAt(++i);
                switch (next) {
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'b': sb.append('\b'); break;
                    case '0': sb.append('\0'); break;
                    case 'Z': sb.append((char) 26); break;
                    // \" \' \\ 及 MySQL 未定义转义：均还原为字符本身
                    default: sb.append(next); break;
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}