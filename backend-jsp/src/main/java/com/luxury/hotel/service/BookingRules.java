package com.luxury.hotel.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * 预订、房态相关的纯规则集合。
 *
 * <p>把这些判断从 {@link BookingService} 与 {@link RoomStatusService} 中抽出来，
 * 一是避免同一套日期/状态规则在多处复制，二是让规则可以脱离数据库直接做单元测试。</p>
 *
 * <p>日期区间统一采用「左闭右开」：入住日算住宿，离店日不算。例如 12-06 入住、
 * 12-09 离店表示住 12-06、12-07、12-08 三晚，12-09 当天房间已经可以出售。</p>
 */
// 【文件导读】这个文件是预订业务里的「纯规则工具箱」：只做日期计算、日期区间判断、订单状态流转判断和房态推导，
// 完全不连数据库、不读 Session、不碰页面，给一个输入就返回一个结果，所以可以在没有 MySQL 的情况下直接跑单元测试。
// 谁在用：BookingService 用它算住宿晚数（nightsBetween）、校验状态是否合法（isValidStatus）、校验状态流转（isAllowedTransition）、
// 校验能否办理入住（isCheckInWindowOpen）；RoomStatusService 用它推导房间状态（resolveRoomStatus）；BookingRulesTest 逐个验证这些规则。
// 规则从哪里来：订单状态对应 schema.sql 里 bookings.booking_status 的 MySQL 枚举值；住宿区间统一采用「左闭右开」，
// 即入住日算住宿、离店日不算（12-06 入住、12-09 离店 = 住 3 晚，12-09 当天可以卖给下一位客人）。
// 为什么单独拆出来：同一套规则如果散落在各个 Service 里，改一处漏一处；集中在这里既方便复用，也方便答辩时直接指着代码讲规则。
// 注意：真正查数据库时，BookingService 和 RoomDao 的 SQL 里也手写了同样的日期条件（例如 check_in_date < ? AND check_out_date > ?），
// 它们与这里的 overlaps / stayCoversDate 语义一致，改动日期规则时必须两边一起改。
public final class BookingRules {

    /** 系统认可的预订状态。 */
    // public static final 表示「公开、属于类本身、赋值后不可再指向别的对象」的常量：不用 new 对象就能用 BookingRules.STATUSES 访问。
    // Set<String> 是一个不允许重复的集合（集合里放的是字符串），Set.of(...) 创建出来的是不可修改的集合，别人无法往里面 add 新状态。
    // 这 5 个值正好对应数据库 bookings.booking_status 枚举允许的取值：待支付 PENDING、已确认 CONFIRMED、已入住 CHECKED_IN、
    // 已取消 CANCELLED、已完成 COMPLETED；枚举里的书写顺序和这里的顺序无关。
    public static final Set<String> STATUSES =
            Set.of("PENDING", "CONFIRMED", "CHECKED_IN", "CANCELLED", "COMPLETED");

    /** 会占用房间、阻止同期重复预订的状态。 */
    // 注意这不是 3 个 Java 字符串的集合，而是一段带单引号的 SQL 文本片段，内容是 'PENDING','CONFIRMED','CHECKED_IN'。
    // BookingService 拼 SQL 时会写成 booking_status IN (这里的内容)，用来表示「待支付、已确认、已入住」这三种订单占着房间、会阻止同期重复预订。
    // 已取消 CANCELLED 和已完成 COMPLETED 的订单不再占房，所以不在这段过滤条件里；取消订单后同一房间同一日期马上可以再卖。
    // 把它定义成常量并由 BookingService 引用，是为了让「哪些状态占房」只有这一处定义，不会出现查询和下单判断不一致。
    public static final String OCCUPYING_STATUS_FILTER = "'PENDING','CONFIRMED','CHECKED_IN'";

    // 构造器被声明为 private（私有），外部代码无法 new BookingRules()；配合类声明上的 final（不可被继承），这是一个标准的工具类写法。
    // 因为所有方法都是 static（静态，属于类而不属于某个对象），调用时直接写 BookingRules.方法名(...)，不需要创建实例。
    // 方法体留空即可，这个构造器存在的唯一目的就是阻止实例化。
    private BookingRules() {
    }

    // 判断传入的状态字符串是不是系统认可的状态之一。参数 status 是待检查的字符串；返回 true 表示合法，false 表示不合法。
    // 先判断 status != null 是为了避免对 null 调用 contains 时出现空指针异常；STATUSES.contains 是区分大小写的精确匹配，
    // 所以小写的 pending 会返回 false。调用方 BookingService.updateBookingStatus 会先把用户输入 trim 并转成大写再来调用。
    // 作用：在把状态写进数据库之前先拦截非法值，否则 MySQL 的 enum 列会直接抛 SQL 异常，接口只能返回 500，提示不友好。
    public static boolean isValidStatus(String status) {
        return status != null && STATUSES.contains(status);
    }

    /**
     * 预订状态机：
     * PENDING → CONFIRMED / CANCELLED；
     * CONFIRMED → CHECKED_IN / CANCELLED；
     * CHECKED_IN → COMPLETED；其余（含已取消、已完成）不再流转。
     */
    // 判断订单能否从 from 状态直接变成 to 状态，也就是「订单状态机」的规则表；from、to 都是状态字符串，返回 true 表示允许，false 表示不允许。
    // 允许的路径只有 5 条：待支付 PENDING 只能去已确认 CONFIRMED（支付成功）或已取消 CANCELLED；
    // 已确认 CONFIRMED 只能去已入住 CHECKED_IN（前台办理入住）或已取消 CANCELLED；已入住 CHECKED_IN 只能去已完成 COMPLETED（前台办理退房）。
    // 已取消 CANCELLED 和已完成 COMPLETED 是终点状态，不能再变成别的状态；from 或 to 为 null 时直接返回 false，属于防御性判断。
    // 注意「新状态和当前状态相同」不在这里返回 true，BookingService 会先单独判断 status.equals(locked.status())，相同就只补发通知、不重复流转。
    // 如果这里返回 false，BookingService.validateTransition 会抛出 400 业务异常，前台或用户会看到类似 Booking status cannot change from ... to ... 的提示。
    public static boolean isAllowedTransition(String from, String to) {
        if (from == null || to == null) {
            return false;
        }
        // 这是 Java 的 switch 表达式：根据 from 的值挑一个分支，分支用 -> 直接给出结果，整个 switch 的结果作为方法返回值。
        // default 分支覆盖 CANCELLED、COMPLETED 以及任何未知字符串，统一返回 false（不允许流转）。
        // 例如老师问「待支付能不能直接变成已完成」：走 PENDING 分支，只有 CONFIRMED 或 CANCELLED 才为 true，所以返回 false，防止跳过支付和入住。
        return switch (from) {
            case "PENDING" -> "CONFIRMED".equals(to) || "CANCELLED".equals(to);
            case "CONFIRMED" -> "CHECKED_IN".equals(to) || "CANCELLED".equals(to);
            case "CHECKED_IN" -> "COMPLETED".equals(to);
            default -> false;
        };
    }

    /** 住宿晚数，离店日不计入。 */
    // 计算住宿晚数：参数 checkIn 是入住日，checkOut 是离店日，都是不带时区的日期对象 LocalDate；返回值是两者相差的天数（long 长整数）。
    // 例：12-06 入住、12-09 离店，返回 3，表示 12-06、12-07、12-08 三晚，离店日 12-09 不计入；这也是 BookingService 计算总价的乘数。
    // 任一日期为 null 时返回 0，避免空指针异常；如果传入的离店日早于入住日，ChronoUnit.DAYS.between 会得到负数，
    // 本方法本身不做拦截，因为调用方 BookingService.validateStay 已经保证离店日严格晚于入住日。
    public static long nightsBetween(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            return 0;
        }
        // ChronoUnit.DAYS 表示「按天计」的时间单位，between(起, 止) 返回两个日期之间相差的完整天数，结果是 止 - 起。
        return ChronoUnit.DAYS.between(checkIn, checkOut);
    }

    /**
     * 两个住宿区间是否冲突（左闭右开）：
     * 已有.check_in &lt; 新.check_out 且 已有.check_out &gt; 新.check_in。
     */
    // 判断「已有的一个住宿区间」和「新来的一个住宿区间」是否冲突。四个参数依次是：已有订单入住日、已有订单离店日、新订单入住日、新订单离店日。
    // 判定公式：已有入住日 < 新离店日 并且 已有离店日 > 新入住日，两个条件同时成立才算冲突；任一日期为 null 时返回 false（视为不冲突，防御性处理）。
    // 日期例子（已有订单 12-06 入住、12-09 离店）：新订单 12-09 入住、12-11 离店 → 12-06 < 12-11 成立但 12-09 > 12-09 不成立，不冲突，
    // 因为前一位客人 12-09 上午退房、新客人 12-09 下午入住，两人不抢同一晚；新订单 12-08 入住、12-10 离店 → 两个条件都成立，冲突，因为 12-08 这一晚两人都要住。
    // 为什么用「<」和「>」而不是「<=」「>=」：正是因为左闭右开，离店日当天不算住宿，同一天退房+入住不算重叠。
    // 如实说明：目前主流程的数据库查询（BookingService.hasOverlappingBooking、checkHotelAvailability）是在 SQL 里直接写同样的不等式，
    // 没有调用这个 Java 方法；它和下面的 stayCoversDate 主要作为规则说明并由 BookingRulesTest 单元测试锁定语义，答辩时不要夸大说数据库查询调用了它。
    public static boolean overlaps(LocalDate existingIn, LocalDate existingOut,
                                   LocalDate newIn, LocalDate newOut) {
        if (existingIn == null || existingOut == null || newIn == null || newOut == null) {
            return false;
        }
        // isBefore 表示「严格早于」，isAfter 表示「严格晚于」；&& 表示两个条件都为真结果才为真。
        return existingIn.isBefore(newOut) && existingOut.isAfter(newIn);
    }

    /** 某个住宿区间是否覆盖指定日期；离店日视为已离店。 */
    // 判断某个住宿区间是否「覆盖」指定日期 date，也就是 date 当天晚上客人是否住在这间房。参数为入住日、离店日、待判断日期。
    // 公式：入住日 <= date 并且 date < 离店日；离店日当天视为已经退房，不算覆盖。任一参数为 null 返回 false。
    // 例子：12-06 入住、12-09 离店时，12-06 返回 true、12-08 返回 true、12-09 返回 false、12-05 返回 false。
    // 用途与现状：它表达的是「今天是否在住宿期内」的语义，RoomDao 实时房态 SQL 里的 check_in_date <= ? AND check_out_date > ? 与它等价；
    // 目前它主要被单元测试验证，生产代码里没有直接调用它，改规则时要保证它和 RoomStatusService / RoomDao 的 SQL 条件同步。
    public static boolean stayCoversDate(LocalDate checkIn, LocalDate checkOut, LocalDate date) {
        if (checkIn == null || checkOut == null || date == null) {
            return false;
        }
        return !checkIn.isAfter(date) && date.isBefore(checkOut);
    }

    /**
     * 是否允许办理入住：不早于入住日，且尚未到离店日。
     */
    // 判断今天 today 是否允许为这张订单办理入住。三个参数分别是服务器当前日期、订单入住日、订单离店日；返回 true 表示可以办理。
    // 公式：入住日 <= 今天 并且 今天 < 离店日，即入住日当天可以入住，离店日当天不能再办入住（客人已经该退房了），任一参数为 null 返回 false。
    // 例子：订单 12-06 入住、12-09 离店。12-05 来办入住 → false（太早）；12-06 → true（入住当天）；12-08 → true（按本规则最后一天仍可办理入住，属于宽松窗口）；12-09 → false（已到离店日）。
    // 调用方是 BookingService.validateCheckIn：返回 false 时它会根据 today.isBefore(checkIn) 区分两种报错文案，
    // 分别提示客人不能在入住日之前入住、或不能在离店日之后入住。注意这只是日期窗口规则，是否维修、房间是否已有在住客人还要另外校验。
    public static boolean isCheckInWindowOpen(LocalDate today, LocalDate checkIn, LocalDate checkOut) {
        if (today == null || checkIn == null || checkOut == null) {
            return false;
        }
        // !today.isBefore(checkIn) 等价于「today 不早于 checkIn」，也就是 today >= checkIn；再与 today < checkOut 同时成立，构成左闭右开区间。
        return !today.isBefore(checkIn) && today.isBefore(checkOut);
    }

    /**
     * 由「是否维修、是否有在住、是否有当期已确认预订」推导对外展示的房态。
     * 维修优先级最高，其次是实际在住，然后是已确认未入住。
     */
    // 根据三个事实推导房间对外展示的房态字符串，返回值只会是 MAINTENANCE / OCCUPIED / BOOKED / AVAILABLE 之一，与 rooms.room_status 枚举取值一致。
    // 参数含义：maintenance 表示房间是否被人工标记为维修；hasCheckedIn 表示该房间是否存在状态为 CHECKED_IN（已入住）的订单；
    // hasCurrentConfirmedStay 表示是否存在「已确认 CONFIRMED 且住宿区间覆盖今天」的订单（已付款、今天确实要住）。
    // 优先级：维修 MAINTENANCE 最高（哪怕有客人在住也先显示维修，且房态刷新不会覆盖人工维修标记）；其次是有客人在住 OCCUPIED；
    // 再次是有今天生效的已确认订单 BOOKED；三者都没有才是可售 AVAILABLE。
    // 谁在调用：RoomStatusService.refresh 把查询到的布尔结果传进来，算出目标房态后写回 rooms.room_status。
    // 如实说明：只认 CHECKED_IN 和覆盖今天的 CONFIRMED，未支付的 PENDING 订单不会让房间显示为 BOOKED。
    public static String resolveRoomStatus(boolean maintenance, boolean hasCheckedIn, boolean hasCurrentConfirmedStay) {
        // 第一优先级：维修标记直接返回 MAINTENANCE，后面的入住和预订事实都不再考虑。
        if (maintenance) {
            return "MAINTENANCE";
        }
        if (hasCheckedIn) {
            return "OCCUPIED";
        }
        if (hasCurrentConfirmedStay) {
            return "BOOKED";
        }
        return "AVAILABLE";
    }
}
