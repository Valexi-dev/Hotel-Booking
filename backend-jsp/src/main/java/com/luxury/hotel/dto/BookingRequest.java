package com.luxury.hotel.dto;

import java.time.LocalDate;

/**
 * 创建预订（POST /api/bookings）的请求体。
 * 日期区间采用左闭右开语义：入住日计入住宿、离店日不计入。
 */
// 【文件导读】BookingRequest 是创建订单接口 POST /api/bookings 的请求体，前端 booking-wizard.js 点“确认支付”且属于新订单时，把用户、房间、日期、人数、优惠码组成 JSON 发过来。
// 解析方式：BookingServlet.doPost 调 BaseApiServlet.readJson，由 Jackson 按属性名把 JSON 反序列化成本类对象；日期字段是 LocalDate，JSON 必须写 ISO 格式 yyyy-MM-dd（如 2026-12-06），JsonUtil 注册了 JavaTimeModule 才能识别；多传的未知字段会被忽略。
// 服务端校验分两层：Servlet 的 validate(body) 先做字段级检查（必填、入住日不早于今天、离店日晚于入住日、人数至少 1），失败返回 HTTP 400 和 {error: Validation Failed, errors: {字段: 提示}}；随后检查归属（管理员可替任何人下单，其他人 userId 必须等于登录用户 id，否则 403）。Service.createBooking 再查一次日期和人数，并做业务校验（房间存在、非维修、容量、日期冲突、用户存在、优惠码有效），失败抛 ApiException 变成 400/404 的 {message}。
// 成功时返回 201 和 BookingDTO；续付场景（URL 已带 bookingId）不会重新提交本请求体，booking-wizard.js 只调 /api/payments。
public class BookingRequest {

    // 下面六个字段都是 private，且没有 @NotNull 之类的 Bean Validation 注解：JSP 主站用普通 Servlet，校验逻辑手写在 BookingServlet.validate 和 BookingService 里（原 Spring 版才用注解）。
    // userId：下单用户 id，对应 users.id；前端从 localStorage 的 user.userId 取（登录时由 JWT 用户资料写入）；必填，Servlet 和 Service 都会判空，缺失返回 400；普通顾客和员工只能填自己的 id，填别人的会 403，ADMIN 可以代客下单。
    // roomId：要预订的房间 id，对应 rooms.room_id；前端从 book.jsp 的 #room-data JSON 里的 room.roomId 取；必填；Service 会 SELECT ... FOR UPDATE 锁房间，不存在 404、维修中 400、人数超容量 400、日期有重叠订单 400。
    // checkInDate：入住日，LocalDate；必填，Servlet 校验不能早于服务器今天（等于今天可以），Service 再校验一次；左闭右开区间，入住日计入住宿。
    // checkOutDate：离店日，LocalDate；必填，必须严格晚于 checkInDate（同一天等于没住，不允许）；住宿晚数 = checkOutDate 减 checkInDate，离店日不计入。
    // guestCount：入住人数，Integer；必填且至少 1，Servlet 与 Service 都检查；还会在 Service 里与房间 capacity 比较，超过容量报 400；前端传 Number(guests.value)。
    // promoCode：可选优惠码；前端只有用户在第 3 步成功应用优惠后才把大写后的码放进请求，否则传 null；Service 会 trim 后按标题忽略大小写查 promotions 表 status = 'ACTIVE' 的活动，查不到或非 ACTIVE 返回 404；注意这里不检查 start_date/end_date（日期校验只在 PromotionService.verifyPromoCode 里），所以下单时对过期活动的拦截依赖 verify 是否已把状态写成 EXPIRED，这是当前实现的真实边界。
    private Long userId;
    private Long roomId;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Integer guestCount;
    private String promoCode;

    // 这个类没有写构造器，Java 编译器会自动补一个 public 的无参构造器；Jackson 反序列化时先调用它创建空对象，再按 JSON 键名找 setter：userId 调 setUserId、checkInDate 调 setCheckInDate，依此类推。
    // 反过来，本类如果被放进 request 属性，JSP EL 写 ${bookingRequest.roomId} 会调用 getRoomId()；不过它只作为接口请求体使用，页面里并不直接渲染它。
    // getter/setter 全是简单的返回和赋值，没有格式转换或校验；所有规则都在 Servlet/Service 手工完成，校验失败的响应格式由 BaseApiServlet.writeValidationError 统一生成。
    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getRoomId() {
        return roomId;
    }

    public void setRoomId(Long roomId) {
        this.roomId = roomId;
    }

    public LocalDate getCheckInDate() {
        return checkInDate;
    }

    public void setCheckInDate(LocalDate checkInDate) {
        this.checkInDate = checkInDate;
    }

    public LocalDate getCheckOutDate() {
        return checkOutDate;
    }

    public void setCheckOutDate(LocalDate checkOutDate) {
        this.checkOutDate = checkOutDate;
    }

    public Integer getGuestCount() {
        return guestCount;
    }

    public void setGuestCount(Integer guestCount) {
        this.guestCount = guestCount;
    }

    public String getPromoCode() {
        return promoCode;
    }

    public void setPromoCode(String promoCode) {
        this.promoCode = promoCode;
    }
}
