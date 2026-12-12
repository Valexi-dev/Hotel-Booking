package com.luxury.hotel.view;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 图表计算的单元测试：刻度、轴顺序、占比与环形分段规则。
 */
class DashboardChartsTest {

    private static Map<String, BigDecimal> revenue(String... monthThenAmount) {
        Map<String, BigDecimal> data = new LinkedHashMap<>();
        for (int i = 0; i < monthThenAmount.length; i += 2) {
            data.put(monthThenAmount[i], new BigDecimal(monthThenAmount[i + 1]));
        }
        return data;
    }

    @Test
    void niceTicksFollowRechartsSequence() {
        assertEquals(List.of(0.0, 1500.0, 3000.0, 4500.0, 6000.0),
                DashboardCharts.niceTicks(6000, 5));
        // 数据只有 3000 时不会套用 6000 的固定上限，而是生成 0/750/1500/2250/3000。
        assertEquals(List.of(0.0, 750.0, 1500.0, 2250.0, 3000.0),
                DashboardCharts.niceTicks(3000, 5));
    }

    @Test
    void revenueTicksUseTheLargestMonthAndFallBackWhenEmpty() {
        assertEquals(List.of(0.0, 1500.0, 3000.0, 4500.0, 6000.0),
                DashboardCharts.revenueTicks(revenue("Jan", "1200", "Feb", "4500")));
        assertEquals(6000.0, DashboardCharts.revenueTickMax(revenue("Jan", "1200", "Feb", "4500")), 1e-9);
        // 全零/空数据时使用 0~1000 的兜底刻度，保证坐标轴不会退化成一条线。
        assertEquals(List.of(0.0, 250.0, 500.0, 750.0, 1000.0),
                DashboardCharts.revenueTicks(revenue("Jan", "0")));
    }

    @Test
    void revenueAxisIsOrderedTopDown() {
        List<Map<String, Object>> axis = DashboardCharts.revenueAxis(revenue("Jan", "4500"));
        assertEquals(5, axis.size());
        assertEquals("6000", axis.get(0).get("label"));
        assertEquals("0", axis.get(4).get("label"));
        assertEquals(6000.0, (Double) axis.get(0).get("value"), 1e-9);
    }

    @Test
    void revenuePointsKeepOrderAndTranslateLabels() {
        List<Map<String, Object>> points = DashboardCharts.revenuePoints(
                revenue("Jan", "1200.50", "Feb", "0"), key -> "月份-" + key);
        assertEquals(2, points.size());
        assertEquals("月份-Jan", points.get(0).get("month"));
        assertEquals(new BigDecimal("1200.50"), points.get(0).get("revenue"));
        assertEquals(BigDecimal.ZERO, points.get(1).get("revenue"));
    }

    @Test
    void formatTickDropsTrailingZeros() {
        assertEquals("1500", DashboardCharts.formatTick(1500.0));
        assertEquals("750.5", DashboardCharts.formatTick(750.5));
    }

    @Test
    void occupancyRowsComputePercentAndColors() {
        Map<String, Long> rates = new LinkedHashMap<>();
        rates.put("AVAILABLE", 2L);
        rates.put("BOOKED", 1L);
        rates.put("OCCUPIED", 1L);
        rates.put("MAINTENANCE", 0L);

        List<Map<String, Object>> rows = DashboardCharts.occupancyRows(rates, key -> key);
        assertEquals(4, rows.size());
        assertEquals(50.0, (Double) rows.get(0).get("percent"), 1e-9);
        assertEquals(25.0, (Double) rows.get(1).get("percent"), 1e-9);
        assertEquals(0.0, (Double) rows.get(3).get("percent"), 1e-9);
        assertEquals(DashboardCharts.OCCUPANCY_COLORS[0], rows.get(0).get("color"));
        assertEquals(DashboardCharts.OCCUPANCY_COLORS[3], rows.get(3).get("color"));
    }

    @Test
    void occupancySegmentsSkipEmptyCategoriesAndKeepGap() {
        Map<String, Long> rates = new LinkedHashMap<>();
        rates.put("AVAILABLE", 1L);
        rates.put("BOOKED", 1L);
        rates.put("OCCUPIED", 0L);
        rates.put("MAINTENANCE", 0L);

        List<Map<String, Object>> segments =
                DashboardCharts.occupancySegments(DashboardCharts.occupancyRows(rates, key -> key));
        assertEquals(2, segments.size());
        String firstDash = (String) segments.get(0).get("dash");
        // 两项各占半环（约 219.9），扣掉 5° 缺口后长度约 213.8。
        assertTrue(firstDash.startsWith("213.8 "), "实际 dash: " + firstDash);
        assertEquals("0.0", String.valueOf(segments.get(0).get("offset")));
        assertEquals("-219.9", String.valueOf(segments.get(1).get("offset")));
    }

    @Test
    void emptyOccupancyProducesNoSegments() {
        assertTrue(DashboardCharts.occupancySegments(List.of()).isEmpty());
    }
}
