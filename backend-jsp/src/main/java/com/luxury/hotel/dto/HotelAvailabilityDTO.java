package com.luxury.hotel.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 酒店维度的可订房汇总：针对指定的住宿日期与人数，给出总房数、
 * 可订房数以及每间房不可订的具体原因。
 */
// 【文件导读】HotelAvailabilityDTO 是“某家酒店在某段日期、某个人数下，所有房间能不能订”的汇总结果，对应接口 GET /api/bookings/availability?hotelId=&checkIn=&checkOut=&guests=。
// 谁生成：BookingServlet.checkHotelAvailability 解析并校验查询参数（hotelId、checkIn、checkOut 必填，guests 缺省 1，日期需离店晚于入住且入住不早于今天），然后调 BookingService.checkHotelAvailability；Service 用一条带相关子查询的 SQL 查 rooms 表并统计 bookings 冲突数，逐间构造 RoomAvailabilityDTO 塞进本对象。
// 谁在读：BookingServlet 把本对象用 writeJson 序列化成 JSON；hotel-detail.jsp 的“查询空房”表单用 LUX.api 请求后，脚本遍历 data.rooms 调 applyRoomState 给每间房打标签、禁用不可订房间的预订按钮，并用 data.availableRooms 和 data.totalRooms 显示有房/无房的汇总。
// 重要限制：这是一次只读快照，不加锁也不预留房间；从查询到真正点支付之间别人可能订走，最终能否下单以 BookingService.createBooking 在事务里锁房间后的复核为准。
public class HotelAvailabilityDTO {

    // 下面字段由 Service 逐个 set，没有校验注解；它是响应对象，值都来自请求参数和数据库查询结果。
    // hotelId：被查询的酒店 id，对应 hotels.hotel_id，由请求参数 hotelId 原样回填；页面用它确认结果属于当前酒店。
    // checkIn、checkOut：本次查询的入住日和离店日，LocalDate，由请求参数回填，JSON 输出 yyyy-MM-dd；Service 内部用它们绑定冲突子查询的日期条件。
    // guestCount：查询时的人数，int，由请求参数 guests 回填（Servlet 未传时默认 1）；Service 用它与每间房的 capacity 比较来判断 CAPACITY。
    // totalRooms：该酒店的房间总数，等于 rooms.size()，即 rooms 表中 hotel_id 匹配的行数；它统计的是“房间间数”，不是床位或可住人数。
    // availableRooms：可订房间数，Service 每遇到 reason 为 null 的房间就加 1；页面用它判断显示有房还是无房以及可订数量提示。
    // rooms：每间房的详细结果列表，元素类型是 RoomAvailabilityDTO（字段 roomId、roomNumber、capacity、available、reason）；字段声明时初始化为 new ArrayList<>()，避免未赋值时出现 null；JSON 里是数组，页面 forEach 逐间更新标签，reason 取值 MAINTENANCE（维修中）、CAPACITY（人数超限）、BOOKED（日期被占），null 表示可订。
    private Long hotelId;
    private LocalDate checkIn;
    private LocalDate checkOut;
    private int guestCount;
    private int totalRooms;
    private int availableRooms;
    private List<RoomAvailabilityDTO> rooms = new ArrayList<>();

    // getter/setter 按 JavaBean 属性规则命名：EL 里 ${availability.hotelId} 调 getHotelId()，${availability.availableRooms} 调 getAvailableRooms()；Jackson 输出 JSON 键 hotelId、checkIn、checkOut、guestCount、totalRooms、availableRooms、rooms。
    // LocalDate 字段靠 JsonUtil 注册的 JavaTimeModule 序列化成 ISO 字符串；List<RoomAvailabilityDTO> 会递归按元素 getter 转成对象数组，所以嵌套的 RoomAvailabilityDTO 不需要额外转换。
    // 反序列化不是本类的主要用途，但保留的 setter 让测试或其他客户端也能用 JSON 构造它；所有字段都是简单读写，没有业务逻辑。
    public Long getHotelId() {
        return hotelId;
    }

    public void setHotelId(Long hotelId) {
        this.hotelId = hotelId;
    }

    public LocalDate getCheckIn() {
        return checkIn;
    }

    public void setCheckIn(LocalDate checkIn) {
        this.checkIn = checkIn;
    }

    public LocalDate getCheckOut() {
        return checkOut;
    }

    public void setCheckOut(LocalDate checkOut) {
        this.checkOut = checkOut;
    }

    public int getGuestCount() {
        return guestCount;
    }

    public void setGuestCount(int guestCount) {
        this.guestCount = guestCount;
    }

    public int getTotalRooms() {
        return totalRooms;
    }

    public void setTotalRooms(int totalRooms) {
        this.totalRooms = totalRooms;
    }

    public int getAvailableRooms() {
        return availableRooms;
    }

    public void setAvailableRooms(int availableRooms) {
        this.availableRooms = availableRooms;
    }

    public List<RoomAvailabilityDTO> getRooms() {
        return rooms;
    }

    // setRooms 是唯一带逻辑的 setter：如果传入 null，就改成 new ArrayList<>() 而不是保留 null。
    // 这样即使调用方没查任何房间，JSON 里 rooms 也是空数组，JSP 或脚本遍历时不会空指针；正常流程里 Service 会传入实际列表，这段判空只是兜底。
    public void setRooms(List<RoomAvailabilityDTO> rooms) {
        this.rooms = rooms == null ? new ArrayList<>() : rooms;
    }
}
