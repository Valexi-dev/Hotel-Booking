package com.luxury.hotel.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 预订展示对象：包含订单本身、入住人信息以及房间/酒店的冗余字段，
 * 字段结构与原 Spring Boot 接口返回的预订数据保持一致。
 */
// 【文件导读】BookingDTO 是预订的“展示对象”（DTO = Data Transfer Object，专门在层与层、服务端与浏览器之间搬数据的类），把一笔订单本身和页面要显示的用户、房间、酒店信息装在一起。
// 数据来源：BookingService.map(ResultSet) 执行 SELECT_BOOKING 时把 bookings b 与 users u、rooms r、hotels h 四张表 JOIN 后的一行映射进来；所以除订单字段外，还带有 userEmail、userName、roomNumber、hotelName 等冗余展示字段，页面不用再查一次库。
// 谁在读它：① ViewServlet 的 /dashboard、/staff、/book 把 List<BookingDTO> 或单个 BookingDTO 放进 request 属性，customer-dashboard.jsp、staff-dashboard.jsp、book.jsp 用 EL 读取；② BookingServlet 的 GET /api/bookings、/my、/{id}、POST /api/bookings、PUT /{id}/status、PUT /{id}/cancel 把它序列化成 JSON；③ booking-wizard.js 下单后读 bookingId 和 totalAmount 继续支付，并读 userFirstName、userLastName、userEmail 填收据。
// 读法提示：JSP 里常见 ${booking.bookingStatus}、${booking.totalAmount}、${booking.hotelNameZh}；脚本里是 data.bookingId、data.totalAmount 这样的 JSON 字段，名字都来自下面的 getter。
public class BookingDTO {

    // 下面字段都是 private，没有校验注解：这是“读出来给页面看”的对象，值由数据库和 Service 计算，字段校验发生在下单请求 BookingRequest 那边。
    // bookingId：订单主键，对应 bookings.booking_id（bigint 自增）；页面用它拼取消/改状态接口 /api/bookings/{id}/cancel、/status，以及续付链接 /book?bookingId=...。
    // userId：下单用户 id，对应 bookings.user_id（外键 users.id）；写通知、取消退款时用来找用户，页面一般不直接显示。
    // userEmail：下单用户邮箱，来自 JOIN 的 users.email；/book 续付时 ViewServlet 拿它和当前登录邮箱比对，防止改 URL 支付别人的订单，收据上也显示它。
    // userName：用户全名，不是表里的列，而是 BookingService.map 里用 first_name + 空格 + last_name 拼出来的；列表卡片在不需要分语言显示姓名时直接用它。
    // userFirstName、userLastName：名和姓，分别来自 users.first_name、users.last_name；staff-dashboard.jsp 和 booking-wizard.js 会根据中英文界面调整姓和名的前后顺序，所以两个字段都保留。
    // roomId：房间 id，对应 bookings.room_id（外键 rooms.room_id）；续付时 ViewServlet 用它重新查出房间，员工端用它判断同一房间是否已有在住客人。
    // roomNumber：房号，来自 rooms.room_number（varchar(20)）；订单卡片显示 Room 101，通知文案里也会拼上它。
    // hotelName、hotelNameZh：酒店英文名和中文名，来自 hotels.hotel_name（NOT NULL）和 hotels.hotel_name_zh（可为 null）；JSP 用 msg.hotelField(booking, 'hotelName') 按当前语言选一个，中文缺失时会回退到英文。
    // hotelId：酒店 id，来自 hotels.hotel_id；订单卡片上的“写评价”按钮把 data-review-hotel 设为它，通知和权限判断也会用到。
    // checkInDate、checkOutDate：入住日和离店日，对应 bookings.check_in_date、bookings.check_out_date（date NOT NULL），在 Java 里是 LocalDate，JSON 输出形如 2026-12-06；采用左闭右开语义，离店日不计住宿；页面显示日期、判断待支付订单是否过期（入住日早于今天）都用它。
    // guestCount：入住人数，对应 bookings.guest_count（int NOT NULL）；页面显示“X 位住客”，下单时已在 Service 校验不超过房间容量。
    // totalAmount：订单总金额，对应 bookings.total_amount（decimal(10,2) NOT NULL），用 BigDecimal 精确保存；由房价 × 晚数再按优惠码打折算出；customer-dashboard.jsp 用 stripTrailingZeros 显示，支付时必须与它完全一致。
    // bookingDate：下单时间，对应 bookings.booking_date（datetime(6)，可为 null），是 LocalDateTime 不是入住日；/my 和 /dashboard 的列表按它倒序排，最新订单在最前。
    // bookingStatus：订单状态，对应 bookings.booking_status 枚举，取值 PENDING（待支付）、CONFIRMED（已确认）、CHECKED_IN（已入住）、COMPLETED（已完成）、CANCELLED（已取消）；页面用它决定徽章颜色、显示“继续支付/取消预订”按钮，员工端用它分出待入住和待退房两张清单。
    private Long bookingId;
    private Long userId;
    private String userEmail;
    private String userName;
    private String userFirstName;
    private String userLastName;
    private Long roomId;
    private String roomNumber;
    private String hotelName;
    private String hotelNameZh;
    private Long hotelId;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Integer guestCount;
    private BigDecimal totalAmount;
    private LocalDateTime bookingDate;
    /** bookingStatus 取值：PENDING / CONFIRMED / CHECKED_IN / CANCELLED / COMPLETED。 */
    private String bookingStatus;

    // 下面每个 getter/setter 都只读写一个字段，成对出现，这是 JavaBean 的“属性”约定：私有字段加公开的 getXxx/setXxx。
    // JSP 的 EL 表达式按属性名找 getter：${booking.bookingStatus} 调 getBookingStatus()，${booking.totalAmount} 调 getTotalAmount()；如果 getter 不存在，EL 会报属性找不到，所以字段名和 getter 名必须严格对应。
    // Jackson 序列化时也按 getter 生成 JSON 键：getBookingId 对应 bookingId、getCheckInDate 对应 checkInDate；因为 JsonUtil 注册了 JavaTimeModule 并关闭时间戳输出，LocalDate 会写成 2026-12-06 这样的 ISO 字符串，LocalDateTime 写成 2026-12-21T14:30:00。
    // 反向填充发生在 BookingService.map(rs)：它 new 一个空 DTO 后逐个调用 setter 把数据库列写进去；未查到的列或 SQL NULL 保持 null，JSON 中显示为 null。
    public Long getBookingId() {
        return bookingId;
    }

    public void setBookingId(Long bookingId) {
        this.bookingId = bookingId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getUserFirstName() {
        return userFirstName;
    }

    public void setUserFirstName(String userFirstName) {
        this.userFirstName = userFirstName;
    }

    public String getUserLastName() {
        return userLastName;
    }

    public void setUserLastName(String userLastName) {
        this.userLastName = userLastName;
    }

    public Long getRoomId() {
        return roomId;
    }

    public void setRoomId(Long roomId) {
        this.roomId = roomId;
    }

    public String getRoomNumber() {
        return roomNumber;
    }

    public void setRoomNumber(String roomNumber) {
        this.roomNumber = roomNumber;
    }

    public String getHotelName() {
        return hotelName;
    }

    public void setHotelName(String hotelName) {
        this.hotelName = hotelName;
    }

    public String getHotelNameZh() {
        return hotelNameZh;
    }

    public void setHotelNameZh(String hotelNameZh) {
        this.hotelNameZh = hotelNameZh;
    }

    public Long getHotelId() {
        return hotelId;
    }

    public void setHotelId(Long hotelId) {
        this.hotelId = hotelId;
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

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public LocalDateTime getBookingDate() {
        return bookingDate;
    }

    public void setBookingDate(LocalDateTime bookingDate) {
        this.bookingDate = bookingDate;
    }

    public String getBookingStatus() {
        return bookingStatus;
    }

    public void setBookingStatus(String bookingStatus) {
        this.bookingStatus = bookingStatus;
    }
}
