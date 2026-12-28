package com.luxury.hotel.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 预订日期与状态规则的单元测试。
 *
 * <p>重点覆盖「左闭右开」的住宿区间：离店日不算住宿，当天房间应可再次出售。</p>
 */
// 【文件导读】这是 BookingRules 规则的 JUnit 5 单元测试类，只验证「纯规则函数」的输出对不对，不启动 Tomcat、不连 MySQL、也不发 HTTP 请求。
// 测试对象：状态白名单 isValidStatus、状态机 isAllowedTransition、晚数 nightsBetween、区间重叠 overlaps、
// 日期覆盖 stayCoversDate、入住窗口 isCheckInWindowOpen、房态优先级 resolveRoomStatus。
// 怎么运行：在 backend-jsp 目录用 Maven 执行测试（mvn test），测试框架 JUnit 5 会自动找到带 @Test 注解的方法逐个执行；
// 每个方法内部用 assertTrue / assertFalse / assertEquals 做断言，任何一条断言不成立就抛 AssertionError，Maven 报告该测试失败。
// 导入说明：org.junit.jupiter.api.Test 是 JUnit 5 的测试标记注解；Assertions.* 的静态导入让代码可以直接写 assertTrue(...) 而不用写 Assertions.assertTrue(...)。
// 类和方法都没写 public：JUnit 5 允许包级可见（同一个 package 下能访问即可），测试类放在 com.luxury.hotel.service 包下，与 BookingRules 同包。
// 常量 IN / OUT 固定为 2026-12-06 和 2026-12-09：写死日期而不是取当前日期，保证任何一天跑测试结果都相同。
// 如实说明：本测试类只覆盖不依赖数据库的纯规则；BookingService 里涉及 JDBC、行锁、事务提交回滚的流程没有单元测试覆盖。
class BookingRulesTest {

    // IN 和 OUT 是两个测试用固定日期常量：IN 表示入住日 2026-12-06，OUT 表示离店日 2026-12-09，两者相差 3 晚。
    // LocalDate.of(年, 月, 日) 创建不带时区、不带时分秒的日期对象；LocalDate 不可变，运算后返回新对象，例如 OUT.plusDays(2) 得到 12-11，OUT.minusDays(1) 得到 12-08。
    // private static final 表示类内共享、赋值后不能再改的常量，测试方法里统一引用它们，避免每个方法重复写日期导致前后不一致。
    private static final LocalDate IN = LocalDate.of(2026, 12, 6);
    private static final LocalDate OUT = LocalDate.of(2026, 12, 9);

    // 第一个测试：订单状态机允许与禁止的流转。
    // @Test 是 JUnit 5 的注解，贴在方法上表示「这是一个测试用例」，不需要 main 方法，测试框架会自己调用它。
    // 前提：不连数据库，直接把「当前状态、目标状态」两个字符串传给 BookingRules.isAllowedTransition。
    // 动作：下面 4 条 assertTrue 依次验证合法路径：PENDING→CONFIRMED（支付成功）、PENDING→CANCELLED（未支付直接取消）、
    // CONFIRMED→CHECKED_IN（前台办理入住）、CHECKED_IN→COMPLETED（前台办理退房）；assertTrue 要求表达式结果为 true。
    @Test
    void allowedTransitionsFollowTheStateMachine() {
        assertTrue(BookingRules.isAllowedTransition("PENDING", "CONFIRMED"));
        assertTrue(BookingRules.isAllowedTransition("PENDING", "CANCELLED"));
        assertTrue(BookingRules.isAllowedTransition("CONFIRMED", "CHECKED_IN"));
        assertTrue(BookingRules.isAllowedTransition("CHECKED_IN", "COMPLETED"));

        // 接着 4 条 assertFalse 验证非法路径，assertFalse 要求表达式结果为 false：
        // PENDING 不能跳过支付和入住直接变 COMPLETED；已完成 COMPLETED 不能再取消（住完不能走取消退款流程）；
        // 已取消 CANCELLED 不能重新变回 CONFIRMED；from 为 null 时也返回 false（防御空值，避免空指针）。
        // 业务含义：状态只能沿「待支付→已确认→已入住→已完成」或中途取消前进，不能跳步、不能倒退；
        // BookingService.updateBookingStatus 调用同一个方法，不合法就抛 400，前台页面会看到状态无法变更的错误提示。
        assertFalse(BookingRules.isAllowedTransition("PENDING", "COMPLETED"));
        assertFalse(BookingRules.isAllowedTransition("COMPLETED", "CANCELLED"));
        assertFalse(BookingRules.isAllowedTransition("CANCELLED", "CONFIRMED"));
        assertFalse(BookingRules.isAllowedTransition(null, "CONFIRMED"));
    }

    @Test
    // 第二个测试：状态白名单校验只接受 5 个精确的大写状态。
    // 前提：系统认可的状态是 PENDING、CONFIRMED、CHECKED_IN、CANCELLED、COMPLETED（定义在 BookingRules.STATUSES）。
    // 动作与断言：PENDING、COMPLETED 返回 true；小写 pending 返回 false（contains 区分大小写，所以 BookingService 会先转大写再校验）；
    // UNKNOWN 和 null 返回 false。
    // 业务含义：在写数据库前拦截非法状态，否则 MySQL 的 enum 列会抛 SQL 异常变成 500；非法值现在会被业务层变成 400 提示。
    void statusValidationRejectsUnknownValues() {
        assertTrue(BookingRules.isValidStatus("PENDING"));
        assertTrue(BookingRules.isValidStatus("COMPLETED"));
        assertFalse(BookingRules.isValidStatus("pending"));
        assertFalse(BookingRules.isValidStatus("UNKNOWN"));
        assertFalse(BookingRules.isValidStatus(null));
    }

    @Test
    // 第三个测试：住宿晚数不把离店日算进去。
    // 前提：IN = 12-06 入住，OUT = 12-09 离店。
    // 动作与断言：assertEquals(期望值, 实际值) 比较两个值是否相等，不相等测试失败。
    // nightsBetween(IN, OUT) 期望 3（住 12-06、12-07、12-08 三晚）；IN 到 IN 同一天期望 0 晚；起止日期有 null 也返回 0，不抛空指针。
    // 业务含义：订单总价 = 每晚房价 × 晚数，3 晚就收 3 晚的钱；同一天入住离店在下单校验时会被拒绝，这里的 0 只是规则函数的兜底返回值。
    void nightsExcludeTheCheckoutDay() {
        assertEquals(3, BookingRules.nightsBetween(IN, OUT));
        assertEquals(0, BookingRules.nightsBetween(IN, IN));
        assertEquals(0, BookingRules.nightsBetween(null, OUT));
    }

    @Test
    // 第四个测试：两个住宿区间是否重叠（左闭右开，离店日不算住宿）。
    // 前提：已有订单占用 IN=12-06 到 OUT=12-09，即 12-06、12-07、12-08 三晚。
    // 动作与断言 1：新订单 OUT 到 OUT+2（12-09 到 12-11）调用 overlaps，assertFalse 期望不冲突。
    // 原因：前一位客人 12-09 上午退房，新客人 12-09 下午入住，两人不共享任何一晚，所以「前客退房日接下一单入住」是允许的。
    void overlapUsesHalfOpenIntervals() {
        // 12-09 离店后，12-09 入住的新订单不冲突。
        assertFalse(BookingRules.overlaps(IN, OUT, OUT, OUT.plusDays(2)));
        // 与已有住宿有任何一天重叠都算冲突。
        // 动作与断言 2：新订单 OUT-1 到 OUT+1（12-08 到 12-10），assertTrue 期望冲突。
        // 原因：12-08 这一晚已有订单和新订单都要住，只要重叠一晚就算冲突，下单时会被 400 拒绝。
        assertTrue(BookingRules.overlaps(IN, OUT, OUT.minusDays(1), OUT.plusDays(1)));
        // 正好在入住日前一天离店也不冲突。
        // 动作与断言 3：新订单 IN-2 到 IN（12-04 到 12-06），assertFalse 期望不冲突。
        // 原因：新客人 12-06 上午退房，已有订单客人 12-06 下午才入住，同样不共享夜晚。
        // 业务含义：这条规则让房间能在前一位客人退房当天无缝卖给下一位客人；BookingService 冲突查询 SQL 里的 check_in_date < 新离店日 AND check_out_date > 新入住日 就是同一个公式。
        assertFalse(BookingRules.overlaps(IN, OUT, IN.minusDays(2), IN));
    }

    @Test
    // 第五个测试：住宿区间是否覆盖某一天，用来判断「今天」房间算不算被住。
    // 前提：订单 12-06 入住、12-09 离店。
    // 断言：12-06（入住当天）true；12-08（最后一晚）true；12-09（离店日）false；12-05（入住前一天）false。
    // 业务含义：RoomStatusService 与 RoomDao 用同样口径判断今天是否有已确认客人要住，离店日当天不把房间标成 BOOKED，当天可以再售。
    void stayDoesNotCoverTheCheckoutDay() {
        assertTrue(BookingRules.stayCoversDate(IN, OUT, IN));
        assertTrue(BookingRules.stayCoversDate(IN, OUT, OUT.minusDays(1)));
        assertFalse(BookingRules.stayCoversDate(IN, OUT, OUT));
        assertFalse(BookingRules.stayCoversDate(IN, OUT, IN.minusDays(1)));
    }

    @Test
    // 第六个测试：办理入住的日期窗口是「入住日闭、离店日开」。
    // 前提：订单 12-06 入住、12-09 离店；isCheckInWindowOpen 的第一个参数是「今天」。
    // 断言：今天=12-06（入住当天）true；今天=12-08（离店前一天）true；今天=12-05（早于入住日）false；今天=12-09（离店日当天）false。
    // 业务含义：前台只能在这个窗口内把订单从 CONFIRMED 改成 CHECKED_IN；BookingService.validateCheckIn 校验失败时会区分「还没到入住日」和「已过离店日」两种报错。
    void checkInWindowIsInclusiveOnArrivalAndExclusiveOnDeparture() {
        assertTrue(BookingRules.isCheckInWindowOpen(IN, IN, OUT));
        assertTrue(BookingRules.isCheckInWindowOpen(OUT.minusDays(1), IN, OUT));
        assertFalse(BookingRules.isCheckInWindowOpen(IN.minusDays(1), IN, OUT));
        assertFalse(BookingRules.isCheckInWindowOpen(OUT, IN, OUT));
    }

    @Test
    // 第七个测试：房态推导的优先级从高到低是维修、在住、已预订、可售。
    // 前提：resolveRoomStatus 的三个布尔参数依次表示「是否维修、是否有 CHECKED_IN 在住订单、是否有覆盖今天的 CONFIRMED 订单」。
    // 断言：三者都 true → MAINTENANCE（维修压过一切）；维修 false、在住 true、已确认 true → OCCUPIED（在住压过已预订）；
    // 维修 false、在住 false、已确认 true → BOOKED；三者都 false → AVAILABLE。
    // 业务含义：RoomStatusService.refresh 把这个结果写回 rooms.room_status；维修标记永远优先，任何订单或支付操作都不会把它覆盖掉。
    void roomStatusPrefersMaintenanceThenOccupiedThenBooked() {
        assertEquals("MAINTENANCE", BookingRules.resolveRoomStatus(true, true, true));
        assertEquals("OCCUPIED", BookingRules.resolveRoomStatus(false, true, true));
        assertEquals("BOOKED", BookingRules.resolveRoomStatus(false, false, true));
        assertEquals("AVAILABLE", BookingRules.resolveRoomStatus(false, false, false));
    }

    @Test
    void manualBlocksHaveNoImplicitDepartureButAutomaticStatesDo() {
        assertTrue(BookingRules.blocksNewBookings("MAINTENANCE", "AUTO"));
        assertTrue(BookingRules.blocksNewBookings("OCCUPIED", "ADMIN"));
        assertTrue(BookingRules.blocksNewBookings("BOOKED", "STAFF"));
        assertFalse(BookingRules.blocksNewBookings("OCCUPIED", "AUTO"));
        assertFalse(BookingRules.blocksNewBookings("BOOKED", "AUTO"));
        assertFalse(BookingRules.blocksNewBookings("AVAILABLE", "ADMIN"));
    }
}
