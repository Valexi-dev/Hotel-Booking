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
 * 已有库仅做增量升级，避免重复导入演示数据。
 */
// 【文件导读】SchemaInitializer 是数据库「自动初始化器」：只被 DataSourceListener.contextInitialized 调用（前提是 AppConfig.initSchema() 为 true，即 APP_INIT_SCHEMA 默认 true），用于在一键启动、数据库还是空库时自动建表并灌入演示数据。
// 以 users 表区分已有库和空库，有数据时不重复导入 seed.sql。
// 脚本在哪：backend-jsp/src/main/resources/schema.sql 与 seed.sql，Maven 打包后位于 WAR 的 WEB-INF/classes 目录下，通过类加载器 ClassLoader.getResourceAsStream 读取（读的是 classpath 资源，不是磁盘上的绝对路径文件）。
// 执行顺序为什么不能反：seed.sql 里全是 INSERT，表必须先由 schema.sql 建好；而且 seed.sql 是 mysqldump 按表名字母序导出的，bookings 的 INSERT 排在 rooms、users 之前，不关闭 FOREIGN_KEY_CHECKS 会因外键引用的行还不存在而失败。
// 失败后果：脚本里单条 SQL 失败只在 executeScript 里记 warn 并继续，可能留下「部分表、部分数据」的不完整库，之后访问相关页面会 500；连接获取失败、读脚本 IO 失败则抛 IllegalStateException，经 DataSourceListener 关闭连接池并让应用启动失败。
// 工具类写法：类声明为 final、构造器私有、方法全部 static，直接用 SchemaInitializer.initialize(dataSource) 调用，不需要 new。
// 对照版本：backend/ 的 Spring Boot 版没有这个类，它靠 spring.jpa.hibernate.ddl-auto=update 让 Hibernate 自动建/改表，种子数据靠手工导入；本类是在纯 Servlet 容器里的手工初始化实现。
// 读代码建议：先看 initialize（主流程），再看 schemaExists、executeScript，最后看 stripComments 与 splitStatements 两个文本处理助手。
public final class SchemaInitializer {

    // SLF4J 日志记录器：启动时「跳过初始化」、初始化完成条数、单条语句失败原因都会打到控制台（由 logback.xml 配置输出）。
    private static final Logger log = LoggerFactory.getLogger(SchemaInitializer.class);

    // 私有构造器 + final 类：这是一个工具类，所有方法都是 static，不需要也不能实例化；私有构造器阻止外部 new SchemaInitializer()。
    private SchemaInitializer() {
    }

    // 初始化数据库：唯一对外方法；参数 dataSource 是 DataSourceListener 刚创建好、已放进 ServletContext 的 HikariCP 连接池。
    // 返回值 void；失败时抛 IllegalStateException（运行时异常），会被 DataSourceListener 的 catch 捕获，关闭连接池并让应用启动失败。
    // 已有库只检查新增字段，空库才运行建表和演示数据脚本。
    // 举例：第一次启动空库 → users 不存在 → 建 13 张表并导入 8 家酒店、房型、账号、订单等演示数据；第二次启动 → users 已存在 → 打印 Database schema already present; skipping schema.sql and seed.sql. 后直接返回。
    // 注意：整个初始化没有显式事务（连接默认自动提交），每条语句独立生效；中途个别语句失败不会整体回滚。
    // 老师可能追问：如果脚本执行到一半失败了怎么办？→ 初始化没有显式事务，已执行成功的语句不会回滚；单条失败会被 executeScript 记 warn 后跳过，可能留下不完整的库；只有连接级或读脚本级异常才会抛 IllegalStateException 让应用启动失败。
    public static void initialize(DataSource dataSource) {
        // 探测是否已初始化：users 表存在就跳过。为什么以 users 表为准：它是账号体系的核心表，被很多表的外键引用；但这也意味着如果上次初始化只建好了 users 而其他表缺失，下次启动会误判为「已初始化」而跳过——这是当前启发式判断的局限。
        // 跳过时打印一条 info 日志，方便确认启动时到底有没有执行建表。
        if (schemaExists(dataSource)) {
            ensureRoomStatusSource(dataSource);
            log.info("Database schema already present; skipping schema.sql and seed.sql.");
            return;
        }

        // try-with-resources 同时管理 Connection 和 Statement：代码块结束时按声明的逆序自动关闭（先关 Statement，再关 Connection），Connection.close() 实际是把连接归还连接池；中途抛异常也会关。
        // 这里用 Statement 而不是 PreparedStatement：执行的 SQL 全部来自打包好的 schema.sql / seed.sql 静态脚本，不含用户输入，不需要参数占位，也就没有注入风险；Statement.execute(sql) 可以执行任意 SQL。
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            // SET FOREIGN_KEY_CHECKS=0 是 MySQL/MariaDB 的会话级变量，只对当前这条连接生效，临时关闭外键约束检查。
            // 为什么必须关：seed.sql 按表名字母顺序导出，bookings、payments 等带外键的 INSERT 排在 rooms、users、hotels 之前，若开启外键检查会因引用的主键尚不存在而插入失败。
            // 小提示：如果脚本执行中途抛异常导致没走到下面的 SET FOREIGN_KEY_CHECKS=1，这条连接归还池时可能仍处于关闭外键检查的状态；正常成功路径会恢复，这是当前实现的简化。
            statement.execute("SET FOREIGN_KEY_CHECKS=0");
            // 先执行 schema.sql 建表：里面是 13 条 CREATE TABLE IF NOT EXISTS（amenities、bookings、favorites、hotels、notifications、payments、promotions、reviews、room_amenities、room_categories、rooms、staff、users），带主键、唯一索引和外键。
            // 返回成功执行的语句条数，存进 schemaStatements 用于最后日志统计。
            int schemaStatements = executeScript(statement, "schema.sql");
            // 再执行 seed.sql 灌演示数据：全是 INSERT 语句（酒店、房型、分类、设施、用户账号、员工、订单、支付、评价、通知、优惠券等），带显式主键 id。
            // 必须在 schema.sql 之后执行：表不存在时 INSERT 会失败；seed.sql 里没有 favorites 的种子行，所以新库的收藏一开始是空的。
            int seedStatements = executeScript(statement, "seed.sql");
            // 恢复外键检查，保证这条连接归还连接池后处于正常状态，后续业务 SQL 仍受外键约束保护。
            statement.execute("SET FOREIGN_KEY_CHECKS=1");
            // 日志输出成功执行的建表语句数与灌数据语句数；如果条数明显少于脚本里的语句数，说明有语句失败（失败明细在上面每条 warn 里），需要查看日志排查。
            log.info("Database initialisation finished: {} schema statements, {} seed statements.",
                    schemaStatements, seedStatements);
        // catch (SQLException e) 只兜住「借连接、创建 Statement、执行两条 SET」这类连接级失败（executeScript 内部已经逐条 catch 了脚本语句的 SQLException）。
        // 包成 IllegalStateException 抛出后，会一路冒泡到 DataSourceListener 的 catch，关闭连接池并让应用启动失败——数据库初始化连连接都拿不到，继续启动也没有意义。
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialise database", e);
        }
    }

    // 探测数据库是否已经初始化：借一条连接执行 SELECT 1 FROM users LIMIT 1。
    // 返回值：查询执行成功就返回 true（只要 users 表存在，哪怕表里 0 行数据也算已初始化，因为这里没有调用 rs.next() 读结果）；MySQL 抛 SQLException（典型是 Table 'luxury_resort_db.users' doesn't exist，错误码 1146）就返回 false。
    // 为什么不把异常继续往外抛：表不存在是「还没初始化」的正常信号，不是错误。
    // 老师可能追问：users 表存在就一定说明初始化完成了吗？→ 不一定。这里只检查 users 一张表；如果上次初始化中途失败导致 users 已建好但其他表没建，下次启动会误判为已初始化而跳过。更严谨的做法是检查所有表或建一张初始化标记表，本项目保持简单实现。
    private static boolean schemaExists(DataSource dataSource) {
        // try-with-resources 管理三个资源：Connection、Statement、ResultSet，结束时按逆序自动关闭，连接归还连接池。
        // SELECT 1 不取任何列，只用来探测表是否存在；LIMIT 1 让表里有数据时也只返回一行，减少开销。
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT 1 FROM users LIMIT 1")) {
            return true;
        // 查询抛 SQLException 说明表不存在（或数据库连不上），这里统一当作「还没初始化」返回 false；如果是数据库连不上，后面 initialize 借连接时会再次失败并抛出更明确的异常。
        } catch (SQLException e) {
            return false;
        }
    }

    // 执行 classpath 里的一个 SQL 脚本文件，返回成功执行的语句条数。
    // 参数 statement：调用方传入的已打开的 Statement，本方法不关闭它；参数 resource：脚本资源名（"schema.sql" 或 "seed.sql"）。
    // 步骤：① 用类加载器读取资源流，找不到就 warn 并返回 0（不会让启动失败）；② 全部读出并按 UTF-8 解码；③ stripComments 去掉注释和导出残留，splitStatements 按分号切成语句列表；④ 逐条 execute，成功就 executed++，失败只记 warn 并继续下一条；⑤ 返回成功条数。
    // 异常：读取流发生 IOException 时抛 IllegalStateException（读文件失败比单条 SQL 失败严重），会经 initialize → DataSourceListener 让启动失败。
    private static int executeScript(Statement statement, String resource) {
        // 用类加载器从 classpath 读资源：SchemaInitializer.class.getClassLoader().getResourceAsStream(resource) 会在 WEB-INF/classes（源码对应 src/main/resources）里找 schema.sql / seed.sql，返回 InputStream；资源不存在时返回 null。
        // try-with-resources 保证 InputStream 用完自动关闭。
        try (InputStream input = SchemaInitializer.class.getClassLoader().getResourceAsStream(resource)) {
            // 脚本文件不存在：记一条 warn 并返回 0，初始化流程继续往下走——但表或数据没建出来，后面页面查库会报 500。这是「宽容处理」带来的风险，打包时要确认 resources 目录下两个脚本都在。
            if (input == null) {
                log.warn("{} not found on classpath; skipping.", resource);
                return 0;
            }
            // input.readAllBytes() 一次读出全部字节（Java 9+），再用 StandardCharsets.UTF_8 解码成字符串；必须指定 UTF-8，否则中文酒店名、中文地址会乱码。脚本只有几百 KB，一次读入内存没有问题。
            String script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            // 两步文本处理：先 stripComments 去掉注释行和 LOCK/UNLOCK TABLES 等导出残留，再 splitStatements 按分号切成一条条独立 SQL，放进 List<String>。
            // 先删注释再切分：避免注释里的分号或残留字符干扰切分逻辑。
            List<String> statements = splitStatements(stripComments(script));
            // executed 统计成功执行的语句数；下面用 for-each 遍历每条 SQL，逐条 try/catch：执行成功就 executed++，失败就 warn 并继续执行下一条，不让一条语句失败中断整个初始化。
            int executed = 0;
            for (String sql : statements) {
                try {
                    // 执行一条完整 SQL：成功则 executed++；失败进入下面的 catch，记录警告后继续下一条。
                    statement.execute(sql);
                    executed++;
                } catch (SQLException e) {
                    // 单条 SQL 失败只记 warn：{} 是占位符，依次替换成脚本名、数据库返回的错误信息、abbreviate(sql) 截断后的 SQL。
                    // 为什么要继续而不是中断：初始化脚本对「已经存在」等情况有一定容忍度，个别语句失败时仍然让应用起来；代价是可能留下不完整的库，所以启动后要看日志里的 statement failed 提示。
                    log.warn("{} statement failed (continuing): {} - {}", resource, e.getMessage(), abbreviate(sql));
                }
            }
            return executed;
        // 读脚本时的 IO 异常（流读取失败等）包成 IllegalStateException 抛出，消息 Failed to read 脚本名；这是运行时异常，会沿 initialize → DataSourceListener 传播，最终关闭连接池并让应用启动失败。
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read " + resource, e);
        }
    }

    // 已有库不重跑 seed。默认 AUTO，历史订单缓存不会被误当成管理员指令。
    private static void ensureRoomStatusSource(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet columns = statement.executeQuery(
                    "SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE() "
                    + "AND table_name = 'rooms' AND column_name = 'room_status_source'")) {
                if (columns.next()) return;
            }
            try {
                statement.executeUpdate("ALTER TABLE rooms ADD COLUMN room_status_source "
                        + "ENUM('AUTO','ADMIN','STAFF') NOT NULL DEFAULT 'AUTO'");
            } catch (SQLException e) {
                if (e.getErrorCode() != 1060) throw e; // 另一实例已并发补齐同一列。
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot upgrade rooms.room_status_source", e);
        }
    }

    // 去掉脚本中的 SQL 注释与 LOCK/UNLOCK TABLES 等导出残留语句，只保留可执行的 DDL/DML。
    // 过滤 mysqldump 导出脚本里的非执行内容，只留下真正可执行的 DDL/DML。
    // 被跳过的行：空行；以 -- 或 # 开头的注释行；以 /*! 或 /*M! 开头的 MySQL 条件注释行（schema.sql、seed.sql 开头有大量 /*!40101 SET ... */、/*!999999 沙箱模式等导出残留）；以 LOCK TABLES、UNLOCK TABLES 开头的锁表语句。
    // 实现：用 script.split 配合正则按任意换行符（CRLF、LF、CR）切行，逐行 trim 后判断前缀，保留的行重新用换行符拼接成新字符串。因为这些残留都独占整行，按行过滤最简单可靠。
    // 注意：这里只处理整行注释，不处理行尾注释；如果漏过滤了某条残留，执行时会失败并在 executeScript 里记 warn 跳过。
    private static String stripComments(String script) {
        StringBuilder cleaned = new StringBuilder(script.length());
        for (String line : script.split("\\R")) {
            // trim() 去掉行首尾空白，方便用 startsWith 判断前缀；下面连续的 continue 就是「跳过这一行」，最后 cleaned.append(line).append('\n') 才把有效行留下来。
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
    // 按分号把整个脚本切成一条条 SQL 语句，返回 List<String>。
    // 为什么不能直接按分号 split：INSERT 的字符串内容里可能出现分号、引号（例如英文评论、地址），简单按分号切会把一条 INSERT 从中间切断，导致语法错误。
    // 算法：一个字符一个字符扫描，用四个布尔标记记录当前状态——singleQuote（单引号字符串内）、doubleQuote（双引号字符串内）、backtick（反引号标识符内）、escaped（前一个字符是反斜杠转义）。只有在所有引号状态都为 false 时遇到分号，才认为一条语句结束。
    // 局限：不支持 DELIMITER 切换和存储过程，但本项目的两个脚本只有 CREATE TABLE 和 INSERT，够用。
    private static List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean singleQuote = false;
        boolean doubleQuote = false;
        boolean backtick = false;
        boolean escaped = false;

        // 逐字符扫描：script.length() 是字符总数，script.charAt(i) 取第 i 个字符；循环变量 i 从 0 走到 length-1。
        for (int i = 0; i < script.length(); i++) {
            char ch = script.charAt(i);
            // escaped 为 true 表示上一个字符是字符串里的反斜杠，当前字符要被当作普通字符原样追加，并立刻把 escaped 复位，不能再触发引号切换。
            // 例子：字符串里的反斜杠加单引号表示一个普通的单引号字符，不是字符串结束符，靠这个标记就不会误判。
            if (escaped) {
                current.append(ch);
                escaped = false;
                continue;
            }
            // 只有在引号内部（singleQuote、doubleQuote、backtick 任一为 true）时，反斜杠才被当作转义符：追加反斜杠并置 escaped = true，跳过下一字符的特殊判断。
            if (ch == '\\' && (singleQuote || doubleQuote || backtick)) {
                current.append(ch);
                escaped = true;
                continue;
            }
            // 遇到单引号：如果当前不在双引号或反引号内，就切换 singleQuote 状态（开→关、关→开）；双引号、反引号同理。这样字符串内部的引号不会改变外面的状态。
            // 单引号、双引号都是 MySQL 字符串定界符，反引号是标识符定界符（schema.sql 里表名、列名都用反引号包起来）。
            if (ch == '\'' && !doubleQuote && !backtick) {
                singleQuote = !singleQuote;
            } else if (ch == '"' && !singleQuote && !backtick) {
                doubleQuote = !doubleQuote;
            } else if (ch == '`' && !singleQuote && !doubleQuote) {
                backtick = !backtick;
            }

            // 遇到分号且当前不在任何引号内 → 一条语句结束：调用 addStatement 把当前累积的内容加进列表，再用 current.setLength(0) 清空缓冲区准备拼下一条。
            // 否则把当前字符追加到 StringBuilder 里；StringBuilder 是可变的字符序列，适合循环里反复 append，比字符串用 + 拼接快。
            if (ch == ';' && !singleQuote && !doubleQuote && !backtick) {
                addStatement(statements, current);
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        // 循环结束后再调用一次 addStatement：如果脚本最后一条语句末尾没有分号（或最后剩下一段内容），这里会把它补进列表；addStatement 内部会过滤空内容，所以不会产生空语句。
        addStatement(statements, current);
        return statements;
    }

    // 把 StringBuilder 里累积的内容转成字符串、去掉首尾空白，非空才加入 statements 列表；空内容（例如连续分号、末尾换行）直接忽略。
    private static void addStatement(List<String> statements, StringBuilder current) {
        String sql = current.toString().trim();
        if (!sql.isEmpty()) {
            statements.add(sql);
        }
    }

    // 日志截断助手：SQL 不超过 120 个字符就原样返回，超过就取前 120 个字符再加 "..."。
    // 为什么需要：seed.sql 里的 INSERT 很长（包含整段英文描述和图片 URL），失败日志如果把整条 SQL 都打出来会刷屏；截断后既能看到是哪条语句，又不会淹没日志。
    private static String abbreviate(String sql) {
        return sql.length() <= 120 ? sql : sql.substring(0, 120) + "...";
    }
}
