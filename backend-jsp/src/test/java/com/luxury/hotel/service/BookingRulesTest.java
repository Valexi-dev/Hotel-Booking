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
class BookingRulesTest {

    private static final LocalDate IN = LocalDate.of(2026, 12, 6);
    private static final LocalDate OUT = LocalDate.of(2026, 12, 9);

    @Test
    void allowedTransitionsFollowTheStateMachine() {
        assertTrue(BookingRules.isAllowedTransition("PENDING", "CONFIRMED"));
        assertTrue(BookingRules.isAllowedTransition("PENDING", "CANCELLED"));
        assertTrue(BookingRules.isAllowedTransition("CONFIRMED", "CHECKED_IN"));
        assertTrue(BookingRules.isAllowedTransition("CHECKED_IN", "COMPLETED"));

        assertFalse(BookingRules.isAllowedTransition("PENDING", "COMPLETED"));
        assertFalse(BookingRules.isAllowedTransition("COMPLETED", "CANCELLED"));
        assertFalse(BookingRules.isAllowedTransition("CANCELLED", "CONFIRMED"));
        assertFalse(BookingRules.isAllowedTransition(null, "CONFIRMED"));
    }

    @Test
    void statusValidationRejectsUnknownValues() {
        assertTrue(BookingRules.isValidStatus("PENDING"));
        assertTrue(BookingRules.isValidStatus("COMPLETED"));
        assertFalse(BookingRules.isValidStatus("pending"));
        assertFalse(BookingRules.isValidStatus("UNKNOWN"));
        assertFalse(BookingRules.isValidStatus(null));
    }

    @Test
    void nightsExcludeTheCheckoutDay() {
        assertEquals(3, BookingRules.nightsBetween(IN, OUT));
        assertEquals(0, BookingRules.nightsBetween(IN, IN));
        assertEquals(0, BookingRules.nightsBetween(null, OUT));
    }

    @Test
    void overlapUsesHalfOpenIntervals() {
        // 12-09 离店后，12-09 入住的新订单不冲突。
        assertFalse(BookingRules.overlaps(IN, OUT, OUT, OUT.plusDays(2)));
        // 与已有住宿有任何一天重叠都算冲突。
        assertTrue(BookingRules.overlaps(IN, OUT, OUT.minusDays(1), OUT.plusDays(1)));
        // 正好在入住日前一天离店也不冲突。
        assertFalse(BookingRules.overlaps(IN, OUT, IN.minusDays(2), IN));
    }

    @Test
    void stayDoesNotCoverTheCheckoutDay() {
        assertTrue(BookingRules.stayCoversDate(IN, OUT, IN));
        assertTrue(BookingRules.stayCoversDate(IN, OUT, OUT.minusDays(1)));
        assertFalse(BookingRules.stayCoversDate(IN, OUT, OUT));
        assertFalse(BookingRules.stayCoversDate(IN, OUT, IN.minusDays(1)));
    }

    @Test
    void checkInWindowIsInclusiveOnArrivalAndExclusiveOnDeparture() {
        assertTrue(BookingRules.isCheckInWindowOpen(IN, IN, OUT));
        assertTrue(BookingRules.isCheckInWindowOpen(OUT.minusDays(1), IN, OUT));
        assertFalse(BookingRules.isCheckInWindowOpen(IN.minusDays(1), IN, OUT));
        assertFalse(BookingRules.isCheckInWindowOpen(OUT, IN, OUT));
    }

    @Test
    void roomStatusPrefersMaintenanceThenOccupiedThenBooked() {
        assertEquals("MAINTENANCE", BookingRules.resolveRoomStatus(true, true, true));
        assertEquals("OCCUPIED", BookingRules.resolveRoomStatus(false, true, true));
        assertEquals("BOOKED", BookingRules.resolveRoomStatus(false, false, true));
        assertEquals("AVAILABLE", BookingRules.resolveRoomStatus(false, false, false));
    }
}
