package com.luxury.hotel.dto;

/**
 * 单间房在指定酒店/日期/人数下的可订结果。
 * reason 为空表示可订，否则取值 MAINTENANCE（维修）、CAPACITY（人数超限）或 BOOKED（已被占用）。
 */
// 【文件导读】RoomAvailabilityDTO 表示“某家酒店里的某一间房，在用户选的入住/退房日期和人数下能不能订、不能订的原因是什么”，是纯计算结果 DTO，数据库里没有对应表。
// 产生者：BookingService.checkHotelAvailability(hotelId, checkIn, checkOut, guestCount) 用一条 SQL 查该酒店所有房间（rooms 表）并用相关子查询统计 bookings 表里日期重叠且仍占房的订单数（PENDING/CONFIRMED/CHECKED_IN），然后每间房 new 一个 RoomAvailabilityDTO 填好，装进 HotelAvailabilityDTO.rooms 列表返回。
// 入口：酒店详情页 /hotel/{id} 侧栏“查询空房”表单 → 页面脚本把 hotelId、checkIn、checkOut、guests 拼成查询串 → GET /api/bookings/availability → BookingServlet.checkHotelAvailability → 含本 DTO 的 JSON；AuthorizationRules 把 GET /api/bookings/availability 列为公开路径，未登录也能查。
// 页面怎么用：hotel-detail.jsp 里的 applyRoomState(room) 按 room.roomId 找到对应房态标签和“预订”按钮；room.available 为 true 就恢复按钮可点并显示可订，为 false 就用 room.reason 显示“维修中/人数超限/已被预订”并把按钮置灰；父对象里的 availableRooms/totalRooms 用于“可订 X / 共 Y 间”的汇总提示。
// 原因优先级（BookingService 里按顺序判断、只取第一条）：① rooms.room_status 存储值是 MAINTENANCE → reason=MAINTENANCE；② 传入人数 guestCount 大于房间 capacity → CAPACITY；③ 冲突订单数 conflicts 大于 0 → BOOKED；三条都不满足才 reason=null、available=true。
// 重要限制：这是只读快照，不锁房间，查询之后到真正下单之间房间可能被别的客人订走；最终能否下单以 BookingService.createBooking 加锁后的复核为准。
// 对照版本：backend/ 的 Spring 版用同名 DTO 返回给 React 前端，字段含义一致。
public class RoomAvailabilityDTO {

    // 房间主键，来自 rooms.room_id；JSON 键名 roomId。
    // 页面脚本用它拼选择器 [data-room-status-label=...] 和 [data-book-room=...]，把查询结果对应到具体房间卡片。
    private Long roomId;
    // 房号，来自 rooms.room_number；JSON 键名 roomNumber，随 JSON 返回便于识别和调试，页面更新状态时主要用 roomId 定位元素。
    private String roomNumber;
    // 房间最大入住人数，来自 rooms.capacity（表结构 NOT NULL）；用包装类型 Integer 而不是 int，是为了能表示 null——Service 读取时用 rs.wasNull() 防御性判断，容量为空时跳过人数比较。
    // 判断规则：guestCount 大于 capacity 时 reason 记为 CAPACITY。
    private Integer capacity;
    // 是否可订，基本类型 boolean（默认 false）；Service 用 setAvailable(reason == null) 设置：没有不可订原因就是可订。
    // 对应 JSON 字段名 available（来自下面的 isAvailable()），hotel-detail.jsp 脚本据此决定按钮是否可点。
    private boolean available;
    // 不可订原因，可为 null；null 表示可订，否则只可能是三个字符串之一：MAINTENANCE（维修中）、CAPACITY（人数超限）、BOOKED（所选日期区间已被占用）。
    // 页面 reasonLabel(reason) 把它翻译成当前语言的提示文字显示在房态标签上。
    private String reason;

    // JavaBean 说明：下面这些 getter/setter 让 Jackson 能把对象序列化成 JSON、让页面脚本直接读字段；EL 里也按属性名取值（如 ${room.available} 会调用 isAvailable()）。
    // 注意 boolean 字段的读取方法是 isAvailable() 而不是 getAvailable()：JavaBean 规范和 Jackson 都把 isXxx() 映射成属性 available，所以 JSON 键是 available；其余字段按 getXxx 映射成去掉 get、首字母小写的名字。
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

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    // boolean 属性的标准 getter 写法：方法名以 is 开头，Jackson 序列化时输出 JSON 字段 available，hotel-detail.jsp 里读 data.rooms[i].available。
    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
