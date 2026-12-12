package com.luxury.hotel.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据库初始化器：仅在空库（users 表不存在）时执行 schema.sql 与 seed.sql。
 * 已存在数据的库会被跳过，避免重复建表或覆盖演示数据。
 */
public final class SchemaInitializer {

    private static final Logger log = LoggerFactory.getLogger(SchemaInitializer.class);

    private SchemaInitializer() {
    }

    public static void initialize(DataSource dataSource) {
        if (schemaExists(dataSource)) {
            log.info("Database schema already present; skipping schema.sql and seed.sql.");
            return;
        }

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("SET FOREIGN_KEY_CHECKS=0");
            int schemaStatements = executeScript(statement, "schema.sql");
            int seedStatements = executeScript(statement, "seed.sql");
            statement.execute("SET FOREIGN_KEY_CHECKS=1");
            log.info("Database initialisation finished: {} schema statements, {} seed statements.",
                    schemaStatements, seedStatements);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialise database", e);
        }
    }

    private static boolean schemaExists(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT 1 FROM users LIMIT 1")) {
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    private static int executeScript(Statement statement, String resource) {
        try (InputStream input = SchemaInitializer.class.getClassLoader().getResourceAsStream(resource)) {
            if (input == null) {
                log.warn("{} not found on classpath; skipping.", resource);
                return 0;
            }
            String script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            List<String> statements = splitStatements(stripComments(script));
            int executed = 0;
            for (String sql : statements) {
                try {
                    statement.execute(sql);
                    executed++;
                } catch (SQLException e) {
                    log.warn("{} statement failed (continuing): {} - {}", resource, e.getMessage(), abbreviate(sql));
                }
            }
            return executed;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read " + resource, e);
        }
    }

    // 去掉脚本中的 SQL 注释与 LOCK/UNLOCK TABLES 等导出残留语句，只保留可执行的 DDL/DML。
    private static String stripComments(String script) {
        StringBuilder cleaned = new StringBuilder(script.length());
        for (String line : script.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()
                    || trimmed.startsWith("--")
                    || trimmed.startsWith("#")
                    || trimmed.startsWith("/*!")
                    || trimmed.startsWith("/*M!")
                    || trimmed.startsWith("LOCK TABLES")
                    || trimmed.startsWith("UNLOCK TABLES")) {
                continue;
            }
            cleaned.append(line).append('\n');
        }
        return cleaned.toString();
    }

    // 按分号切分语句，同时跟踪单引号/双引号/反引号与转义字符，
    // 避免把字符串字面量里的分号误判成语句结束。
    private static List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean singleQuote = false;
        boolean doubleQuote = false;
        boolean backtick = false;
        boolean escaped = false;

        for (int i = 0; i < script.length(); i++) {
            char ch = script.charAt(i);
            if (escaped) {
                current.append(ch);
                escaped = false;
                continue;
            }
            if (ch == '\\' && (singleQuote || doubleQuote || backtick)) {
                current.append(ch);
                escaped = true;
                continue;
            }
            if (ch == '\'' && !doubleQuote && !backtick) {
                singleQuote = !singleQuote;
            } else if (ch == '"' && !singleQuote && !backtick) {
                doubleQuote = !doubleQuote;
            } else if (ch == '`' && !singleQuote && !doubleQuote) {
                backtick = !backtick;
            }

            if (ch == ';' && !singleQuote && !doubleQuote && !backtick) {
                addStatement(statements, current);
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        addStatement(statements, current);
        return statements;
    }

    private static void addStatement(List<String> statements, StringBuilder current) {
        String sql = current.toString().trim();
        if (!sql.isEmpty()) {
            statements.add(sql);
        }
    }

    private static String abbreviate(String sql) {
        return sql.length() <= 120 ? sql : sql.substring(0, 120) + "...";
    }
}
