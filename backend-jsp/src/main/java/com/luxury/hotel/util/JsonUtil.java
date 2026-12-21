package com.luxury.hotel.util;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * 全局共享的 Jackson 配置：统一处理 Servlet 请求/响应体的 JSON 序列化。
 * 开启了 Java 8 时间类型支持，日期按 ISO 字符串输出，并忽略请求中多余的未知字段。
 */
// 【文件导读】JsonUtil 是 JSON 序列化的全局工具类：整个主站的 API 请求体解析和响应体输出都共用同一个 Jackson ObjectMapper。
// 谁在用：BaseApiServlet.readJson() 用 JsonUtil.MAPPER.readValue 把请求体 JSON 转成 PaymentRequest、PromotionDTO 等 Java 对象；
// writeJson() 用 JsonUtil.MAPPER.writeValue 把 PaymentDTO、List、Map 等写成 JSON 返回浏览器；AuthorizationRules.writeError 也用它写错误体。
// 配置的三件事：支持 Java 8 时间类型（LocalDate/LocalDateTime）、日期输出成 ISO 字符串、忽略请求 JSON 里多余的未知字段。
// 它没有任何实例状态，所以做成 final 类 + 私有构造器 + 公开静态常量 MAPPER，全应用只初始化一次。
public final class JsonUtil {

    // public static final：public 让所有包都能用 JsonUtil.MAPPER；static 表示属于类、全局唯一；final 表示引用不能换。
    // ObjectMapper 是 Jackson 的核心类，负责 Java 对象与 JSON 字符串互转，配置完成后是线程安全的，可以放心被多个请求并发共用。
    // registerModule(new JavaTimeModule())：注册 JSR-310 模块，让 LocalDate、LocalDateTime 这类时间类型能被正确读写（对应 pom 里的 jackson-datatype-jsr310 依赖）。
    // disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)：默认 Jackson 可能把日期写成数组或数字时间戳，关掉后按 ISO 文本输出，
    // 例如 LocalDate 2026-12-21 输出为 2026-12-21，LocalDateTime 输出为 2026-12-21T14:30:00，前端可直接比较和显示。
    // configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)：反序列化时忽略请求 JSON 里 DTO 没有的字段，
    // 比如前端多传了字段或对照版本接口字段略有差异，不会直接报 400；链式调用每个方法都返回 ObjectMapper 自身，所以可以一行接一行地配置。
    public static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    // 私有构造器：防止外部 new JsonUtil()；工具类只需要通过类名访问静态成员，不需要对象。final 修饰类表示不能被继承。
    private JsonUtil() {
    }
}
