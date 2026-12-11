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
 * Server-side bilingual message catalogue plus small view helpers shared by the
 * JSP pages. The catalogue is generated from the same dictionary used by the
 * React frontend so both presentation layers stay in sync.
 */
public class Messages {

    private static final Map<String, Map<String, String>> TRANSLATIONS = new LinkedHashMap<>();
    private static final Map<String, String> DATA_ZH = new LinkedHashMap<>();

    private static final Map<String, int[]> IMAGE_VARIANTS = new LinkedHashMap<>();
    private static final List<String[]> NOTIFICATION_PATTERNS = new ArrayList<>();

    static {
        try (InputStream in = Messages.class.getClassLoader().getResourceAsStream("translations.json")) {
            if (in != null) {
                Map<String, Object> root = JsonUtil.MAPPER.readValue(in, new TypeReference<>() {
                });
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
            // The dictionary is generated at build time; an empty catalogue still renders keys.
        }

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

    private final String lang;
    private final Map<String, String> messages;

    public Messages(String lang) {
        this.lang = "en".equals(lang) ? "en" : "zh";
        this.messages = TRANSLATIONS.getOrDefault(this.lang, Collections.emptyMap());
    }

    public String getLang() {
        return lang;
    }

    public boolean isZh() {
        return "zh".equals(lang);
    }

    public String t(String key) {
        String value = messages.get(key);
        if (value == null) {
            Map<String, String> en = TRANSLATIONS.getOrDefault("en", Collections.emptyMap());
            value = en.get(key);
        }
        return value == null ? key : value;
    }

    public String fmt(String key, Object... args) {
        String text = t(key);
        if (args == null || args.length == 0) {
            return text;
        }
        Matcher matcher = Pattern.compile("\\{(\\w+)}").matcher(text);
        StringBuilder out = new StringBuilder();
        int index = 0;
        while (matcher.find()) {
            Object replacement = index < args.length ? args[index] : null;
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement == null ? "" : String.valueOf(replacement)));
            index++;
        }
        matcher.appendTail(out);
        return out.toString();
    }

    public String data(String value) {
        if (value == null) {
            return "";
        }
        if (!isZh()) {
            return value;
        }
        return DATA_ZH.getOrDefault(value, value);
    }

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

    public String hotelField(Object bean, String field) {
        if (bean == null) {
            return "";
        }
        if (isZh()) {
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

    public String amount(Object amount) {
        if (amount == null) {
            return "0";
        }
        return new DecimalFormat("#,##0.##").format(amount instanceof BigDecimal bd ? bd : new BigDecimal(String.valueOf(amount)));
    }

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

    public int year() {
        return LocalDate.now().getYear();
    }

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

    public String jsonAll() {
        return json(messages);
    }

    public String jsonData() {
        return isZh() ? json(DATA_ZH) : "{}";
    }

    public String notificationTitle(String title) {
        return data(title);
    }

    public String notificationMessage(String message) {
        if (!isZh() || message == null) {
            return message == null ? "" : message;
        }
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

    private static Object read(Object bean, String property) {
        try {
            for (PropertyDescriptor descriptor : Introspector.getBeanInfo(bean.getClass()).getPropertyDescriptors()) {
                if (descriptor.getName().equals(property) && descriptor.getReadMethod() != null) {
                    descriptor.getReadMethod().setAccessible(true);
                    return descriptor.getReadMethod().invoke(bean);
                }
            }
        } catch (Exception ignored) {
            // fall through to null
        }
        return null;
    }

    private static String base(String src) {
        int dot = src.lastIndexOf('.');
        int slash = src.lastIndexOf('/');
        return dot > slash ? src.substring(0, dot) : src;
    }
}
