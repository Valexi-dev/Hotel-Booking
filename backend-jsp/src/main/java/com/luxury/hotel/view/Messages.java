package com.luxury.hotel.view;

import com.fasterxml.jackson.core.type.TypeReference;
import com.luxury.hotel.util.JsonUtil;

import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 服务端的中英双语文案表，以及各 JSP 页面共用的小工具方法。
 * 文案来自与 React 前端相同的字典文件，保证两套界面的措辞保持一致。
 */
// 【文件导读】这是 JSP 主站的中英双语文案表兼“页面小工具”，每个请求都会 new 一个实例。
// 文案从哪来：classpath 下的 translations.json（源文件在 backend-jsp/src/main/resources/translations.json），
// 结构与 React 对照版使用的词典一致，分 translations（界面文案，按 en/zh 两套，约 396 个 key）
// 和 dataTranslations（数据库里的英文枚举/名称 → 中文，约 107 条，如 AVAILABLE→可预订、城市名→中文城市名）。
// 谁创建它：ViewServlet.prepare() 先调 resolveLang() 确定语言，再 new Messages(lang)，放进 request 属性 msg；
// 谁使用它：所有 JSP 通过 EL 调用，如 ${msg.t('nav.home')} 取文案、${msg.fmt('footer.copyright', msg.year())} 填占位符、
// ${msg.data(hotel.city)} 翻译数据值、${msg.hotelField(h, 'hotelName')} 按语言选中文或英文字段、
// ${msg.img(h.image)} 换 webp 图片地址、${msg.json(occupancy)} 把对象安全地序列化成 JSON 嵌进页面。
// 另外 ViewServlet 把 msg::data 作为翻译函数传给 DashboardCharts，翻译图表里的月份和房态名称。
// 类加载时执行一次 static 代码块把词典、图片尺寸表、通知翻译规则读进静态缓存；
// 之后每个请求只持有 lang 和当前语言的文案 Map 两个实例字段，只读不改，所以多线程并发访问是安全的。
public class Messages {

    // 四个静态缓存都用 static final 修饰：static 表示属于类、所有 Messages 实例共享一份，只加载一次；
    // final 表示引用不能再换，只能在下面的 static 代码块里往里 put 数据。
    // TRANSLATIONS：外层 key 是语言（en/zh），内层是“文案 key → 文案文本”的 LinkedHashMap。
    // DATA_ZH：数据值的中文对照表（数据库里存的英文枚举、城市名、房型分类名等）。
    // IMAGE_VARIANTS：原始图片路径 → 预生成的 webp 宽度数组（如 heguangli.jpg 有 800、1600 两种宽度）。
    // NOTIFICATION_PATTERNS：英文通知模板的正则 + 中文翻译模板，顺序与 app.js 里的规则一致。
    // 这里选 LinkedHashMap 是因为它按插入顺序保存条目，遍历、序列化时顺序稳定。
    private static final Map<String, Map<String, String>> TRANSLATIONS = new LinkedHashMap<>();
    private static final Map<String, String> DATA_ZH = new LinkedHashMap<>();

    private static final Map<String, int[]> IMAGE_VARIANTS = new LinkedHashMap<>();
    private static final List<String[]> NOTIFICATION_PATTERNS = new ArrayList<>();

    // 静态初始化块：类第一次被用到时由 JVM 自动执行一次，用来加载词典和常量表，不需要手动调用。
    // 注意这是类级别的共享状态，只读不写，所以不用担心并发问题。
    static {
        // try-with-resources 写法：圆括号里创建的 InputStream 会在 try 块结束时自动 close，不用写 finally；
        // getResourceAsStream 从类路径（打包后是 WEB-INF/classes）读取 translations.json，找不到时返回 null。
        try (InputStream in = Messages.class.getClassLoader().getResourceAsStream("translations.json")) {
            if (in != null) {
                Map<String, Object> root = JsonUtil.MAPPER.readValue(in, new TypeReference<>() {
                });
                // 把 JSON 根对象拆成两部分读取：translations 是双层 Map（语言 → 文案 Map），dataTranslations 下只有 zh 一层。
                // 这里用 instanceof Map<?, ?> map 做模式匹配：先判断类型再直接拿到变量 map，避免强制类型转换写错。
                // 读出来的值统一用 String.valueOf 转成字符串再放进缓存，所以词典里即使混进数字也不会出错。
                Object translations = root.get("translations");
                if (translations instanceof Map<?, ?> map) {
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        if (entry.getValue() instanceof Map<?, ?> values) {
                            Map<String, String> strings = new LinkedHashMap<>();
                            values.forEach((k, v) -> strings.put(String.valueOf(k), String.valueOf(v)));
                            TRANSLATIONS.put(String.valueOf(entry.getKey()), strings);
                        }
                    }
                }
                Object data = root.get("dataTranslations");
                if (data instanceof Map<?, ?> map && map.get("zh") instanceof Map<?, ?> zh) {
                    zh.forEach((k, v) -> DATA_ZH.put(String.valueOf(k), String.valueOf(v)));
                }
            }
        } catch (Exception ignored) {
            // 读词典失败（文件缺失、JSON 格式错）时静默忽略：页面会退化成直接显示 key 本身，但不至于整站 500；
            // 这种“尽力而为”的降级在文案层是可以接受的，因为业务数据不依赖词典。
            // 字典在构建期生成；即使为空也不影响页面，此时直接显示原始 key。
        }

        // 登记每张酒店/房型原图有哪些预生成的 webp 宽度（文件放在 webapp/hotels、webapp/rooms 下，如 heguangli-800.webp）。
        // 登记后 img() 会返回最大宽度的 webp 地址，srcset() 会拼出多尺寸候选让浏览器按屏幕挑选；
        // 没登记的图片（比如管理员新填的外部 URL）则原样返回，不影响显示。
        IMAGE_VARIANTS.put("/hotels/heguangli.jpg", new int[]{800, 1600});
        IMAGE_VARIANTS.put("/hotels/jiwusuo-w102.jpg", new int[]{800});
        IMAGE_VARIANTS.put("/hotels/jiwusuo-w202.jpg", new int[]{800});
        IMAGE_VARIANTS.put("/hotels/jiwusuo.png", new int[]{800, 1280});
        IMAGE_VARIANTS.put("/hotels/lixiangzhi-303.jpg", new int[]{800});
        IMAGE_VARIANTS.put("/hotels/lixiangzhi.jpg", new int[]{800, 1600});
        IMAGE_VARIANTS.put("/hotels/qike-deluxe.jpg", new int[]{720});
        IMAGE_VARIANTS.put("/hotels/qike.jpg", new int[]{800});
        IMAGE_VARIANTS.put("/hotels/sheyu.jpg", new int[]{800, 1600});
        IMAGE_VARIANTS.put("/hotels/weimingsong.jpg", new int[]{800, 1600});
        IMAGE_VARIANTS.put("/hotels/xuguang-303.jpg", new int[]{800});
        IMAGE_VARIANTS.put("/hotels/xuguang.jpg", new int[]{800, 1600});
        IMAGE_VARIANTS.put("/hotels/yujian-303.jpg", new int[]{800});
        IMAGE_VARIANTS.put("/hotels/yujian.jpg", new int[]{800});
        IMAGE_VARIANTS.put("/rooms/room-201.jpg", new int[]{480, 960});

        // 通知翻译规则表：每个元素是长度 2 的数组，[0] 是匹配数据库英文通知的正则，[1] 是带 {0}{1} 占位符的中文模板。
        // 数据库 notifications.message 里存的是服务层拼好的英文句子（如预订待付款、支付成功、退款完成、状态更新），
        // 中文界面下 notificationMessage() 会逐条拿正则去套，套中就把括号里捕获到的内容填进模板。
        // 这些规则与 assets/app.js 里的 NOTIFICATION_PATTERNS 一一对应，保证服务端渲染的通知和前端脚本翻译结果一致。
        NOTIFICATION_PATTERNS.add(new String[]{
                "^Your reservation at (.+), Room (.+) is pending payment\\.$",
                "您在{0}{1}号房的预订正在等待付款。"});
        NOTIFICATION_PATTERNS.add(new String[]{
                "^Customer (.+) created booking ID #(\\d+) for (.+)\\.$",
                "客户{0}创建了预订 #{1}（{2}）。"});
        NOTIFICATION_PATTERNS.add(new String[]{
                "^Your payment of ¥(.+) for Room (.+) at (.+) is successful\\.$",
                "您支付 ¥{0}（{2} {1}号房）已成功。"});
        NOTIFICATION_PATTERNS.add(new String[]{
                "^Your payment of ¥(.+) for Room (.+) has been successfully refunded to your original payment method\\.$",
                "您为{1}号房支付的 ¥{0} 已成功退回原支付方式。"});
        NOTIFICATION_PATTERNS.add(new String[]{
                "^Your refund of \\$(.+) for Booking ID: (\\d+) has been processed\\.$",
                "您的退款 ${0}（预订号 {1}）已处理。"});
        NOTIFICATION_PATTERNS.add(new String[]{
                "^Your booking reservation status for Room (.+) has been updated to (.+)\\.$",
                "您{0}号房的预订状态已更新为{1}。"});
        NOTIFICATION_PATTERNS.add(new String[]{
                "^Booking ID #(\\d+) status updated to (.+)\\.$",
                "预订 #{0} 的状态已更新为{1}。"});
    }

    // 实例字段：lang 是当前请求使用的语言代码，只会是 zh 或 en；
    // messages 是当前语言对应的那张“key → 文本”Map，由构造器从静态缓存里挑出来。
    // 因为每个请求都 new 一个新的 Messages，所以切换语言不会互相影响。
    private final String lang;
    private final Map<String, String> messages;

    // 构造器：把传入的 lang 规整成 zh 或 en（除 "en" 之外一律当 "zh"），再从 TRANSLATIONS 里取出对应文案表；
    // getOrDefault 在取不到时返回 Collections.emptyMap()（一个不可变的空表），后面 t() 就能安全地走回退逻辑。
    public Messages(String lang) {
        this.lang = "en".equals(lang) ? "en" : "zh";
        this.messages = TRANSLATIONS.getOrDefault(this.lang, Collections.emptyMap());
    }

    // 返回当前语言代码 zh/en，JSP 或脚本需要判断语言时用。
    public String getLang() {
        return lang;
    }

    // 是否中文界面。下面很多格式化方法都靠它分支：中文姓名“姓在前”、中文日期“年/月/日”、中文数据翻译等。
    public boolean isZh() {
        return "zh".equals(lang);
    }

    // 取一条界面文案：先在当前语言的表里找 key，找不到就去英文表里找（中文漏译时退回英文），
    // 两边都没有就直接把 key 原样返回，页面上会看到类似 nav.xxx 的占位文本，方便开发时发现漏配的 key，而不会抛异常。
    // JSP 里最常见的用法就是 ${msg.t('brand.name')}。
    public String t(String key) {
        String value = messages.get(key);
        if (value == null) {
            Map<String, String> en = TRANSLATIONS.getOrDefault("en", Collections.emptyMap());
            value = en.get(key);
        }
        return value == null ? key : value;
    }

    // 带占位符的文案格式化：先取出 key 的文案，再把里面的 {0}、{1}…… 按出现顺序依次替换成 args。
    // Object... args 是可变参数，调用时可以传任意多个值，方法内部当成数组用（args[0]、args[1]…）。
    // 如果没传参数直接返回原文；实际用到如 footer.jspf 的 ${msg.fmt('footer.copyright', msg.year())}，
    // 以及预订步骤、评价条数等带数字的句子。
    // 细节：正则只认“花括号里是字母数字下划线”的占位符，替换时按出现顺序取 args，占位符里写的是 0 还是 1 并不影响取值顺序；
    // 参数不够时缺的占位符替换成空串。
    public String fmt(String key, Object... args) {
        String text = t(key);
        if (args == null || args.length == 0) {
            return text;
        }
        Matcher matcher = Pattern.compile("\\{(\\w+)}").matcher(text);
        StringBuilder out = new StringBuilder();
        int index = 0;
        // 逐个找到占位符：Matcher.quoteReplacement 用来转义替换文本里的 $ 和反斜杠，
        // 否则参数里如果恰好含 $ 会被当成正则分组引用而抛异常；最后 appendTail 把剩余文本接上。
        while (matcher.find()) {
            Object replacement = index < args.length ? args[index] : null;
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement == null ? "" : String.valueOf(replacement)));
            index++;
        }
        matcher.appendTail(out);
        return out.toString();
    }

    // 翻译“数据值”（不是界面文案）：中文界面下查 DATA_ZH，比如 AVAILABLE→可预订、BOOKED→已预订、Receptionist→前台接待；
    // 查不到就原样返回（比如用户自己填的酒店名、自定义优惠标题），英文界面直接返回原值；null 返回空串。
    // JSP 里大量使用，如 ${msg.data(r.roomStatus)}、${msg.data(r.hotelName)}。
    public String data(String value) {
        if (value == null) {
            return "";
        }
        if (!isZh()) {
            return value;
        }
        return DATA_ZH.getOrDefault(value, value);
    }

    // 拼显示姓名：中文习惯“姓 名”（family + given），英文习惯“名 姓”（given + family）。
    // 任一为空时只显示另一个，都为空返回空串；先 trim 去掉首尾空格。
    // navbar、顾客控制台、预订支付表单的持卡人姓名都用它，例如 ${msg.name(viewUser.firstName, viewUser.lastName)}。
    public String name(String firstName, String lastName) {
        String given = firstName == null ? "" : firstName.trim();
        String family = lastName == null ? "" : lastName.trim();
        if (given.isEmpty()) {
            return family;
        }
        if (family.isEmpty()) {
            return given;
        }
        return isZh() ? family + " " + given : given + " " + family;
    }

    // 按当前语言取酒店对象（或任何带中英文字段的 DTO）的某个字段：中文界面优先取“字段名+Zh”的中文字段，
    // 例如 field 传 "hotelName" 时先读 hotelNameZh；中文字段为空或英文界面就读原字段，中文界面下再经 data() 翻译一次。
    // 为什么用反射：参数类型是 Object，方法名传字符串，这样同一个方法能处理 HotelDTO、RoomDTO 等各种对象，
    // JSP 里写 ${msg.hotelField(h, 'city')} 就行，不用为每种 DTO 写一堆重载。
    // 读取失败或对象为 null 时返回空串，页面不会因为某个字段缺失而报错。
    public String hotelField(Object bean, String field) {
        if (bean == null) {
            return "";
        }
        if (isZh()) {
            // 拼出中文字段名（hotelName → hotelNameZh）交给私有方法 read 反射调用对应的 getter；
            // 值非 null 且不是全空白才采用，否则退回读基础字段。
            Object zh = read(bean, field + "Zh");
            if (zh != null && !String.valueOf(zh).isBlank()) {
                return String.valueOf(zh);
            }
            Object base = read(bean, field);
            return data(base == null ? "" : String.valueOf(base));
        }
        Object base = read(bean, field);
        return base == null ? "" : String.valueOf(base);
    }

    // 把金额格式化成人民币样式：¥ 加千分位、固定两位小数，例如 1234.5 → "¥1,234.50"；null → "¥0.00"。
    // 参数用 Object 是为了兼容 BigDecimal、Double、Long 甚至字符串；是 BigDecimal 就直接用，否则先转字符串再 new BigDecimal。
    // 转换失败（传了非数字）时退化为 "¥" + 原值，不抛异常。
    // 页面用在管理员 KPI 的营收卡片、订单金额等位置，如 ${msg.money(analytics.totalRevenue)}。
    public String money(Object amount) {
        if (amount == null) {
            return "¥0.00";
        }
        BigDecimal value;
        try {
            value = amount instanceof BigDecimal bd ? bd : new BigDecimal(String.valueOf(amount));
        } catch (NumberFormatException e) {
            return "¥" + amount;
        }
        return "¥" + new DecimalFormat("#,##0.00").format(value);
    }

    // 只格式化数字本身、不带货币符号，最多两位小数并去掉多余的 0：格式串 #,##0.## 表示小数位最多两位、有才显示。
    // home.jsp 的房价就是「¥ 符号 + ${msg.amount(hotel.minPrice)}」这样拼出来的；null 返回 "0"。
    public String amount(Object amount) {
        if (amount == null) {
            return "0";
        }
        return new DecimalFormat("#,##0.##").format(amount instanceof BigDecimal bd ? bd : new BigDecimal(String.valueOf(amount)));
    }

    // 把数据库里存的原始图片路径换成页面真正要加载的地址：
    // 空值返回一张 Unsplash 占位图（酒店外景），保证页面上不会出现裂图；
    // 在 IMAGE_VARIANTS 里登记过的路径（如 /hotels/heguangli.jpg）返回预生成的、最大宽度的 webp 变体地址，如 /hotels/heguangli-1600.webp；
    // 没登记的路径（外链或管理员新填的地址）原样返回。
    // JSP 里统一写成 src="${fn:escapeXml(msg.img(h.image))}"，fn:escapeXml 负责 HTML 转义。
    public String img(String src) {
        if (src == null || src.isBlank()) {
            return "https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=75";
        }
        int[] widths = IMAGE_VARIANTS.get(src);
        if (widths == null) {
            return src;
        }
        return base(src) + "-" + widths[widths.length - 1] + ".webp";
    }

    // 生成响应式图片的 srcset 属性值，例如 /hotels/heguangli.jpg 会得到
    // "/hotels/heguangli-800.webp 800w, /hotels/heguangli-1600.webp 1600w"，告诉浏览器每个候选图的宽度，
    // 浏览器根据屏幕宽度和 sizes 属性自动挑合适的一张，手机不用下载 1600 宽的大图。
    // 没登记的图片返回空串，home.jsp 用 c:if 判断非空才输出 srcset 属性。
    public String srcset(String src) {
        int[] widths = IMAGE_VARIANTS.get(src);
        if (widths == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int width : widths) {
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(base(src)).append('-').append(width).append(".webp ").append(width).append('w');
        }
        return builder.toString();
    }

    // 日期显示格式化：中文界面用 yyyy/M/d（如 2026/12/21），英文界面用 M/d/yyyy（如 12/21/2026）；
    // 支持 LocalDate 和 LocalDateTime（后者只取日期部分），null 返回空串，其他类型直接转字符串。
    // hotel-detail.jsp 的评价日期 ${msg.date(r.createdDate)} 用它。
    public String date(Object value) {
        if (value == null) {
            return "";
        }
        DateTimeFormatter formatter = isZh()
                ? DateTimeFormatter.ofPattern("yyyy/M/d")
                : DateTimeFormatter.ofPattern("M/d/yyyy");
        if (value instanceof LocalDate date) {
            return date.format(formatter);
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.toLocalDate().format(formatter);
        }
        return String.valueOf(value);
    }

    // 返回当前年份数字，页脚版权信息 ${msg.fmt('footer.copyright', msg.year())} 用，每年自动更新不用手改。
    public int year() {
        return LocalDate.now().getYear();
    }

    // 把任意 Java 对象序列化成 JSON 字符串，给页面里的 <script type="application/json"> 数据块用。
    // 例如 admin-dashboard.jsp 的 ${msg.json(revenuePoints)}、book.jsp 的 ${msg.json(room)}，前端脚本再 JSON.parse 出来。
    // 安全处理：序列化后把小于号、大于号、& 替换成对应的 Unicode 转义序列（形如反斜杠 u003c），
    // 防止数据里出现 </script> 提前结束脚本块造成 XSS 注入；替换后仍是合法 JSON，浏览器解析结果不变。
    // 序列化失败时返回字符串 "null"，页面脚本拿到 null 后按空数据处理。
    public String json(Object value) {
        try {
            return JsonUtil.MAPPER.writeValueAsString(value)
                    .replace("<", "\\u003c")
                    .replace(">", "\\u003e")
                    .replace("&", "\\u0026");
        } catch (Exception e) {
            return "null";
        }
    }

    // 把当前语言的整张界面文案表序列化成 JSON，head.jspf 用它注入 window.LUX_I18N，
    // 让浏览器端脚本（app.js、booking-wizard.js 等）也能用同一份词典显示提示。
    public String jsonAll() {
        return json(messages);
    }

    // 把数据翻译表注入 window.LUX_DATA：只有中文界面才输出 DATA_ZH，英文界面输出空对象 {}，
    // 前端脚本翻译房态、状态徽章时就能和服务端 JSP 得到一样的中文。
    public String jsonData() {
        return isZh() ? json(DATA_ZH) : "{}";
    }

    // 通知标题的翻译入口：标题在数据库里也是英文固定短语，直接复用 data() 的对照表翻译。
    public String notificationTitle(String title) {
        return data(title);
    }

    // 通知正文的翻译：英文界面或 null 直接返回；中文界面依次拿 NOTIFICATION_PATTERNS 里的正则去匹配整句。
    // 匹配成功就把模板里的 {0}、{1} 依次替换成正则括号里捕获到的内容（再经 data() 翻译），返回中文句子；
    // 所有规则都不匹配（比如以后新增了通知类型但没补规则）就原样返回英文，属于如实存在的降级，不会报错。
    // navbar.jspf 的通知下拉列表用 ${msg.notificationMessage(n.message)} 显示。
    public String notificationMessage(String message) {
        if (!isZh() || message == null) {
            return message == null ? "" : message;
        }
        // 每条规则用 Pattern.compile(pattern[0]).matcher(message) 现编现匹配；matcher.matches() 要求整句完全匹配，
        // 所以正则开头是 ^、结尾是 \.$；匹配后用 group(i) 取第 i 个括号捕获的内容填进模板。
        for (String[] pattern : NOTIFICATION_PATTERNS) {
            Matcher matcher = Pattern.compile(pattern[0]).matcher(message);
            if (matcher.matches()) {
                String text = pattern[1];
                for (int i = 1; i <= matcher.groupCount(); i++) {
                    text = text.replace("{" + (i - 1) + "}", data(matcher.group(i)));
                }
                return text;
            }
        }
        return message;
    }

    // 反射读取 JavaBean 属性的私有工具：用 java.beans.Introspector 拿到 bean 的所有属性描述符，
    // 找到名字等于 property 且有 getter 的那个，调用 getReadMethod().invoke(bean) 拿到属性值。
    // 例如 property="hotelNameZh" 会找到 getHotelNameZh()。setAccessible(true) 允许访问非 public 的 getter；
    // 任何异常都被吞掉并返回 null，交给 hotelField 走回退逻辑。
    private static Object read(Object bean, String property) {
        try {
            for (PropertyDescriptor descriptor : Introspector.getBeanInfo(bean.getClass()).getPropertyDescriptors()) {
                if (descriptor.getName().equals(property) && descriptor.getReadMethod() != null) {
                    descriptor.getReadMethod().setAccessible(true);
                    return descriptor.getReadMethod().invoke(bean);
                }
            }
        } catch (Exception ignored) {
            // 读取失败时不做处理，继续走到末尾返回 null
        }
        return null;
    }

    // 去掉文件扩展名：找到最后一个点号和最后一个斜杠，点在斜杠之后才截断（避免把目录名里的点当扩展名）。
    // 例如 /hotels/heguangli.jpg → /hotels/heguangli，之后 img()/srcset() 再拼上 -800.webp 这类后缀。
    private static String base(String src) {
        int dot = src.lastIndexOf('.');
        int slash = src.lastIndexOf('/');
        return dot > slash ? src.substring(0, dot) : src;
    }
}
