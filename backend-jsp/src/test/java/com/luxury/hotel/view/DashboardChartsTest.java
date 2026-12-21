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
// 【文件导读】这是管理员概览图表工具类 DashboardCharts 的单元测试（JUnit 5），不启动服务器、不连数据库，
// 直接用固定数据调用静态方法，验证刻度、纵轴顺序、百分比、环形分段这些纯计算结果。
// 为什么能脱离 Web 环境测：DashboardCharts 只接收 Map、返回 List，不碰 Servlet、Session 或 DAO，
// 所以可以像做数学题一样逐个函数验证；运行方式是在 backend-jsp 目录下执行 Maven 的 test 阶段（mvn test）。
// 类前面没有 public：JUnit 5 允许测试类和方法是包级可见（package-private），只要在同一个包里即可被发现。
// 文件里有两处静态导入（import static）：assertEquals 和 assertTrue，导入后可以直接写 assertEquals(...) 而不用带 Assertions 前缀。
// 测试共 8 个 @Test 方法，对应 Chart 的 8 条业务规则；每个方法里先准备数据、再调用被测方法、最后用断言核对结果，
// 任何一条断言不成立，测试就会失败并指出实际值与期望值，答辩时可以说“这些用例就是图表算法的验收清单”。
class DashboardChartsTest {

    // 测试辅助方法：把成对传入的字符串参数（月份名, 金额字符串）拼成“月份 -> 营收”的有序 Map。
    // 例如 revenue("Jan", "1200", "Feb", "4500") 得到 {Jan=1200, Feb=4500}。
    // 这里用 LinkedHashMap 而不是 HashMap，是为了固定迭代顺序，让 revenuePoints 等依赖顺序的测试结果稳定；
    // 参数写成 String... monthThenAmount 是可变参数（varargs），调用时想传几对就传几对，循环里 i += 2 每次读一对。
    private static Map<String, BigDecimal> revenue(String... monthThenAmount) {
        Map<String, BigDecimal> data = new LinkedHashMap<>();
        for (int i = 0; i < monthThenAmount.length; i += 2) {
            data.put(monthThenAmount[i], new BigDecimal(monthThenAmount[i + 1]));
        }
        return data;
    }

    // 测试一：niceTicks 生成的刻度序列要和 Recharts（React 对照版的图表库）完全一致。
    // 前提：分别假设数据上界为 6000 和 3000，都希望得到 5 个刻度。
    // 动作：调用 DashboardCharts.niceTicks(6000, 5) 与 niceTicks(3000, 5)。
    // 断言：6000 得到 0、1500、3000、4500、6000；3000 得到 0、750、1500、2250、3000。
    // 验证的业务规则：刻度步长随数据大小自适应（1500 或 750），而不是写死 6000；
    // 这样 JSP 主站和 React 对照版画出来的坐标轴刻度一模一样，切换实现时图表不会“变样”。
    @Test
    void niceTicksFollowRechartsSequence() {
        assertEquals(List.of(0.0, 1500.0, 3000.0, 4500.0, 6000.0),
                DashboardCharts.niceTicks(6000, 5));
        // 数据只有 3000 时不会套用 6000 的固定上限，而是生成 0/750/1500/2250/3000。
        assertEquals(List.of(0.0, 750.0, 1500.0, 2250.0, 3000.0),
                DashboardCharts.niceTicks(3000, 5));
    }

    // 测试二：revenueTicks 以“最大的那个月”为基准取整刻度，数据全为 0 或为空时用 0~1000 兜底。
    // 前提：第一组数据 Jan=1200、Feb=4500，最大是 4500；第二组数据 Jan=0，全零。
    // 动作：分别调用 revenueTicks(...) 和 revenueTickMax(...)。
    // 断言：第一组刻度是 0、1500、3000、4500、6000，纵轴上界为 6000；全零时刻度退回 0、250、500、750、1000。
    // double 比较要带误差 1e-9：浮点数在计算机里有微小舍入误差，不能直接用 == 比较，要允许 0.000000001 的浮动。
    // 验证的业务规则：折线图纵轴永远有 5 条线且不会因为没营收就退化成一条线（上界至少 1000）。
    @Test
    void revenueTicksUseTheLargestMonthAndFallBackWhenEmpty() {
        assertEquals(List.of(0.0, 1500.0, 3000.0, 4500.0, 6000.0),
                DashboardCharts.revenueTicks(revenue("Jan", "1200", "Feb", "4500")));
        assertEquals(6000.0, DashboardCharts.revenueTickMax(revenue("Jan", "1200", "Feb", "4500")), 1e-9);
        // 全零/空数据时使用 0~1000 的兜底刻度，保证坐标轴不会退化成一条线。
        assertEquals(List.of(0.0, 250.0, 500.0, 750.0, 1000.0),
                DashboardCharts.revenueTicks(revenue("Jan", "0")));
    }

    // 测试三：revenueAxis 返回的纵轴刻度必须“从大到小、自上而下”排列。
    // 前提：只有一个月 Jan=4500，最大 4500，所以刻度是 0 到 6000。
    // 动作：调用 DashboardCharts.revenueAxis(revenue("Jan", "4500"))。
    // 断言：一共 5 行；第 0 行标签是 "6000"，第 4 行标签是 "0"，第 0 行的数值是 6000.0。
    // 验证的业务规则：SVG 坐标系的 y 轴向下增大，所以最大值要排在最上面，前端脚本按顺序画网格线时才能上大下小；
    // 标签是去掉小数点的字符串（"6000" 而不是 "6000.0"），直接显示在纵轴旁。
    @Test
    void revenueAxisIsOrderedTopDown() {
        List<Map<String, Object>> axis = DashboardCharts.revenueAxis(revenue("Jan", "4500"));
        assertEquals(5, axis.size());
        assertEquals("6000", axis.get(0).get("label"));
        assertEquals("0", axis.get(4).get("label"));
        assertEquals(6000.0, (Double) axis.get(0).get("value"), 1e-9);
    }

    // 测试四：revenuePoints 要把“月份->营收”转成折线图数据点，保持月份顺序并把月份名交给翻译函数处理。
    // 前提：Jan=1200.50、Feb=0；传入的翻译函数是 lambda：key -> "月份-" + key，模拟 ViewServlet 传入的 msg::data。
    // 动作：调用 DashboardCharts.revenuePoints(数据, 翻译函数)。
    // 断言：共 2 个点；第一个点 month 是 "月份-Jan"，revenue 是 BigDecimal("1200.50")；第二个点 revenue 是 BigDecimal.ZERO。
    // 验证的业务规则：顺序与数据库查询一致（LinkedHashMap），金额原样保留两位小数不丢精度；
    // 金额为 0 的点也保留（画成贴地的点），null 会被替换成 0 而不是让前端拿到 null；
    // 注意 BigDecimal 的 equals 连小数位数都比，"1200.5" 和 "1200.50" 不相等，所以这里特意写 "1200.50"。
    @Test
    void revenuePointsKeepOrderAndTranslateLabels() {
        List<Map<String, Object>> points = DashboardCharts.revenuePoints(
                revenue("Jan", "1200.50", "Feb", "0"), key -> "月份-" + key);
        assertEquals(2, points.size());
        assertEquals("月份-Jan", points.get(0).get("month"));
        assertEquals(new BigDecimal("1200.50"), points.get(0).get("revenue"));
        assertEquals(BigDecimal.ZERO, points.get(1).get("revenue"));
    }

    // 测试五：formatTick 把刻度数值转成页面显示文本时要“去掉多余的小数点”。
    // 前提：一个整数刻度 1500.0，一个带一位小数的刻度 750.5。
    // 动作：分别调用 DashboardCharts.formatTick(...)。
    // 断言：1500.0 输出 "1500"，750.5 输出 "750.5"。
    // 验证的业务规则：纵轴标签要干净好读，不能出现 "1500.0" 或 "750.50"，也不能出现科学计数法。
    @Test
    void formatTickDropsTrailingZeros() {
        assertEquals("1500", DashboardCharts.formatTick(1500.0));
        assertEquals("750.5", DashboardCharts.formatTick(750.5));
    }

    // 测试六：occupancyRows 把各房态的数量换算成明细行（键、翻译后的名称、数量、百分比、颜色）。
    // 前提：LinkedHashMap 依次放入 AVAILABLE=2、BOOKED=1、OCCUPIED=1、MAINTENANCE=0，总数 4；翻译函数原样返回 key。
    // 动作：调用 DashboardCharts.occupancyRows(rates, key -> key)。
    // 断言：共 4 行；第 0 行 50.0%、第 1 行 25.0%、第 3 行 0.0%；第 0 行颜色是 OCCUPANCY_COLORS[0]，第 3 行是 OCCUPANCY_COLORS[3]。
    // 验证的业务规则：百分比保留一位小数（2/4=50.0%），数量为 0 的分类也要出现在明细里（图例仍显示），
    // 颜色按行的位置依次取四种配色，第 0 行深绿、第 3 行灰绿，与 React 版顺序一致。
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

    // 测试七：occupancySegments 把明细行换算成 SVG 圆环每段圆弧的虚线参数，并跳过数量为 0 的分类。
    // 前提：AVAILABLE=1、BOOKED=1、OCCUPIED=0、MAINTENANCE=0，总数 2，两个非零分类各占半环。
    // 动作：先 occupancyRows 生成明细，再传给 occupancySegments。
    // 断言：只生成 2 段（0 的分类不画弧）；第一段 dash 以 "213.8 " 开头；第一段 offset 是 "0.0"，第二段 offset 是 "-219.9"。
    // 数字怎么来的：半径 70 的圆周长约 439.8，半环弧长约 219.9；每段再扣掉 5 度缺口约 6.1，剩下约 213.8；
    // 第二段从第一段结束的位置（219.9）开始，所以偏移写成 -219.9。
    // 验证的业务规则：圆环总长守恒、每段之间留统一缺口、空分类不产生碎片；
    // assertTrue 的第二个参数是失败时输出的说明文字（"实际 dash: ..."），方便定位哪一段算错了。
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

    // 测试八：没有任何入住率明细时，occupancySegments 应返回空列表而不是报错或画出假圆弧。
    // 前提：传入空列表 List.of()。
    // 动作：调用 DashboardCharts.occupancySegments(List.of())。
    // 断言：返回列表 isEmpty() 为 true。
    // 验证的业务规则：页面在无数据时只显示 JSP 里画好的灰色底环，不会出现多余的彩色弧段，也不会抛异常导致 500。
    @Test
    void emptyOccupancyProducesNoSegments() {
        assertTrue(DashboardCharts.occupancySegments(List.of()).isEmpty());
    }
}
