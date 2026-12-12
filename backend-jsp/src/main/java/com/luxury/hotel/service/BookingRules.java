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
public final class BookingRules {

    /** 系统认可的预订状态。 */
    public static final Set<String> STATUSES =
            Set.of("PENDING", "CONFIRMED", "CHECKED_IN", "CANCELLED", "COMPLETED");

    /** 会占用房间、阻止同期重复预订的状态。 */
    public static final String OCCUPYING_STATUS_FILTER = "'PENDING','CONFIRMED','CHECKED_IN'";

    private BookingRules() {
    }

    public static boolean isValidStatus(String status) {
        return status != null && STATUSES.contains(status);
    }

    /**
     * 预订状态机：
     * PENDING → CONFIRMED / CANCELLED；
     * CONFIRMED → CHECKED_IN / CANCELLED；
     * CHECKED_IN → COMPLETED；其余（含已取消、已完成）不再流转。
     */
    public static boolean isAllowedTransition(String from, String to) {
        if (from == null || to == null) {
            return false;
        }
        return switch (from) {
            case "PENDING" -> "CONFIRMED".equals(to) || "CANCELLED".equals(to);
            case "CONFIRMED" -> "CHECKED_IN".equals(to) || "CANCELLED".equals(to);
            case "CHECKED_IN" -> "COMPLETED".equals(to);
            default -> false;
        };
    }

    /** 住宿晚数，离店日不计入。 */
    public static long nightsBetween(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            return 0;
        }
        return ChronoUnit.DAYS.between(checkIn, checkOut);
    }

    /**
     * 两个住宿区间是否冲突（左闭右开）：
     * 已有.check_in &lt; 新.check_out 且 已有.check_out &gt; 新.check_in。
     */
    public static boolean overlaps(LocalDate existingIn, LocalDate existingOut,
                                   LocalDate newIn, LocalDate newOut) {
        if (existingIn == null || existingOut == null || newIn == null || newOut == null) {
            return false;
        }
        return existingIn.isBefore(newOut) && existingOut.isAfter(newIn);
    }

    /** 某个住宿区间是否覆盖指定日期；离店日视为已离店。 */
    public static boolean stayCoversDate(LocalDate checkIn, LocalDate checkOut, LocalDate date) {
        if (checkIn == null || checkOut == null || date == null) {
            return false;
        }
        return !checkIn.isAfter(date) && date.isBefore(checkOut);
    }

    /**
     * 是否允许办理入住：不早于入住日，且尚未到离店日。
     */
    public static boolean isCheckInWindowOpen(LocalDate today, LocalDate checkIn, LocalDate checkOut) {
        if (today == null || checkIn == null || checkOut == null) {
            return false;
        }
        return !today.isBefore(checkIn) && today.isBefore(checkOut);
    }

    /**
     * 由「是否维修、是否有在住、是否有当期已确认预订」推导对外展示的房态。
     * 维修优先级最高，其次是实际在住，然后是已确认未入住。
     */
    public static String resolveRoomStatus(boolean maintenance, boolean hasCheckedIn, boolean hasCurrentConfirmedStay) {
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
