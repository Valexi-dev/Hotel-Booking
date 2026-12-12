package com.luxury.hotel.view;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * 管理员概览页的图表数据计算。
 *
 * <p>这里只做纯计算，不依赖 Servlet、数据库和国际化词典：入参是业务层查询出的
 * 原始统计数据，出参是可以直接交给 JSP/EL 渲染的 Map 列表。这样图表刻度、
 * 占比和环形分段规则都能被单元测试直接覆盖。</p>
 *
 * <p>刻度算法与 Recharts 的 getNiceTickValues 保持一致，因此同一份数据在
 * React 对照版和 JSP 页面会得到完全相同的坐标轴。</p>
 */
public final class DashboardCharts {

    /** 入住率环图的四种分类配色，顺序与 React 版一致。 */
    public static final String[] OCCUPANCY_COLORS = {"#263D35", "#806645", "#B49A72", "#6B7F73"};

    /** 环形图半径（200 单位 viewBox，内径 60、外径 80，取中线 70）。 */
    private static final double RING_RADIUS = 70;

    private DashboardCharts() {
    }

    /**
     * 把「月份 → 营收」映射转成折线图数据点，月份名称按当前语言翻译。
     */
    public static List<Map<String, Object>> revenuePoints(Map<String, BigDecimal> revenueByMonth,
                                                          UnaryOperator<String> label) {
        List<Map<String, Object>> points = new ArrayList<>();
        if (revenueByMonth == null || revenueByMonth.isEmpty()) {
            return points;
        }
        for (Map.Entry<String, BigDecimal> entry : revenueByMonth.entrySet()) {
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("month", label.apply(entry.getKey()));
            point.put("revenue", entry.getValue() == null ? BigDecimal.ZERO : entry.getValue());
            points.add(point);
        }
        return points;
    }

    /**
     * 纵轴刻度，按自上而下的顺序返回，方便 SVG 直接绘制。
     */
    public static List<Map<String, Object>> revenueAxis(Map<String, BigDecimal> revenueByMonth) {
        List<Double> ticks = revenueTicks(revenueByMonth);
        List<Map<String, Object>> axis = new ArrayList<>();
        for (int i = ticks.size() - 1; i >= 0; i--) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("value", ticks.get(i));
            row.put("label", formatTick(ticks.get(i)));
            axis.add(row);
        }
        return axis;
    }

    /** 纵轴上界，用于把营收值换算成像素高度。 */
    public static double revenueTickMax(Map<String, BigDecimal> revenueByMonth) {
        List<Double> ticks = revenueTicks(revenueByMonth);
        return ticks.isEmpty() ? 1 : ticks.get(ticks.size() - 1);
    }

    /** 从 0 到数据最大值生成 5 个整齐刻度；没有数据时退回 0~1000。 */
    public static List<Double> revenueTicks(Map<String, BigDecimal> revenueByMonth) {
        double max = 0;
        if (revenueByMonth != null) {
            for (BigDecimal value : revenueByMonth.values()) {
                if (value != null) {
                    max = Math.max(max, value.doubleValue());
                }
            }
        }
        if (max <= 0) {
            max = 1000;
        }
        return niceTicks(max, 5);
    }

    /**
     * 生成「好看」的刻度序列，行为与 Recharts 的 getNiceTickValues 一致。
     *
     * @param max       数据上界
     * @param tickCount 期望的刻度数量
     */
    public static List<Double> niceTicks(double max, int tickCount) {
        List<Double> ticks = new ArrayList<>();
        if (max <= 0) {
            ticks.add(0d);
            return ticks;
        }
        int correction = 0;
        double step = niceStep(max / (tickCount - 1), correction);
        while (true) {
            double up = Math.ceil(max / step - 1e-9);
            double scaleCount = up + 1;
            if (scaleCount > tickCount) {
                // 刻度太密时逐步放大步长，直到数量不超过期望值。
                step = niceStep(max / (tickCount - 1), ++correction);
                continue;
            }
            if (scaleCount < tickCount) {
                up += tickCount - scaleCount;
            }
            for (int i = 0; i <= (int) Math.round(up); i++) {
                ticks.add(round1(step * i));
            }
            return ticks;
        }
    }

    /** 把粗略步长对齐到 1/2/5 × 10^n 这类易读的数值。 */
    public static double niceStep(double rough, int correction) {
        if (rough <= 0) {
            return 1;
        }
        int digitCount = (int) Math.floor(Math.log10(Math.abs(rough))) + 1;
        double digitValue = Math.pow(10, digitCount);
        double ratio = rough / digitValue;
        double scale = digitCount != 1 ? 0.05 : 0.1;
        return (Math.ceil(ratio / scale) + correction) * scale * digitValue;
    }

    /** 整数刻度不带小数点，其余去掉末尾多余的 0。 */
    public static String formatTick(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) {
            return String.valueOf((long) Math.rint(value));
        }
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /**
     * 入住率分类明细：数量、百分比和颜色，供环图、图例和悬浮提示共用。
     */
    public static List<Map<String, Object>> occupancyRows(Map<String, Long> occupancyRates,
                                                          UnaryOperator<String> label) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (occupancyRates == null) {
            return rows;
        }
        long total = 0;
        for (Long value : occupancyRates.values()) {
            total += value == null ? 0 : value;
        }
        // 保持 Map 的迭代顺序，颜色按位置分配，与 React 图表的渲染顺序一致。
        int index = 0;
        for (Map.Entry<String, Long> entry : occupancyRates.entrySet()) {
            long value = entry.getValue() == null ? 0 : entry.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", entry.getKey());
            row.put("label", label.apply(entry.getKey()));
            row.put("value", value);
            row.put("percent", total == 0 ? 0 : Math.round(value * 1000.0 / total) / 10.0);
            row.put("color", OCCUPANCY_COLORS[index % OCCUPANCY_COLORS.length]);
            rows.add(row);
            index++;
        }
        return rows;
    }

    /**
     * 把明细行换算成 SVG 圆环的虚线参数。
     *
     * <p>半径 70、线宽 20 对应 Recharts 环图的内径 60 / 外径 80；每段留 5°
     * 缺口，模拟原图的 paddingAngle。dashoffset 为负值，让分段沿顺时针排列。</p>
     */
    public static List<Map<String, Object>> occupancySegments(List<Map<String, Object>> rows) {
        List<Map<String, Object>> segments = new ArrayList<>();
        if (rows == null || rows.isEmpty()) {
            return segments;
        }
        long total = 0;
        for (Map<String, Object> row : rows) {
            total += ((Number) row.get("value")).longValue();
        }
        if (total <= 0) {
            return segments;
        }
        double circumference = 2 * Math.PI * RING_RADIUS;
        double gap = circumference * 5.0 / 360.0;
        double cursor = 0;
        for (Map<String, Object> row : rows) {
            long value = ((Number) row.get("value")).longValue();
            if (value <= 0) {
                continue;
            }
            double arc = circumference * value / (double) total;
            double length = Math.max(0, arc - gap);
            Map<String, Object> segment = new LinkedHashMap<>();
            segment.put("color", row.get("color"));
            segment.put("dash", round1(length) + " " + round1(circumference - length));
            segment.put("offset", round1(-cursor));
            segments.add(segment);
            cursor += arc;
        }
        return segments;
    }

    /** 保留一位小数，避免 JSP 输出过长的小数串。 */
    static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
