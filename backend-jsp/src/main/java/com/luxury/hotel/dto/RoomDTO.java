package com.luxury.hotel.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.luxury.hotel.service.BookingRules;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 房间展示对象，额外返回只读的房态来源。
 * roomStatus 为当前有效房态，roomStatusSource 标识 AUTO、STAFF 或 ADMIN。
 */
// 【文件导读】RoomDTO 是房间的展示/请求两用对象：既装从数据库查出来的房间信息（给页面房间卡片、后台房型表格和 REST 接口），也接收后台新增/编辑房间时提交的 JSON。
// 数据来源（读）：RoomDao.query()/map() 从 rooms 表取 room_id、hotel_id、category_id、room_number、floor_number、capacity、price_per_night、room_size、image，JOIN hotels 取 hotel_name、hotel_name_zh，JOIN room_categories 取 category_name，再用 attachAmenities 从 room_amenities JOIN amenities 批量补上设施名称集合 amenities。
// 管理员指定的房态优先，处于 AUTO 时由订单推导。
// 谁在用它：① 页面：ViewServlet.hotelDetail 把 findByHotelId 的结果放进 request 属性 rooms 交给 hotel-detail.jsp；ViewServlet.book 用 findById 交给 book.jsp；ViewServlet.adminDashboard 把 findAll 的结果交给 admin-dashboard.jsp 和管理端脚本；② REST：RoomServlet（/api/rooms 的查询、新增、修改、删除、改房态）与 HotelServlet（/api/hotels/{id}/rooms、/available-rooms）；③ 写操作：RoomServlet 把请求体 JSON 反序列化成 RoomDTO 交给 RoomDao.insert/update，用到 hotelId、categoryId、roomNumber、floorNumber、capacity、pricePerNight、roomSize、image、roomStatus。
// 页面实际读的字段：hotel-detail.jsp 用 room.roomId、room.roomNumber、room.categoryName、room.pricePerNight、room.roomSize、room.floorNumber、room.capacity、room.amenities、room.roomStatus、room.image；admin-dashboard.js 用这些字段回填编辑弹窗并提交表单。
// 对照版本：backend/ 的 Spring 版也有同名 RoomDTO，字段名一致，React 前端按同样的 JSON 结构渲染。
public class RoomDTO {

    // 房间主键，对应 rooms.room_id（自增）；查询时由 RoomDao.map 填入，新增时前端不传。
    // hotel-detail.jsp 的 data-room-status-label、data-book-room 等属性都用 ${room.roomId} 绑定到具体房间，页面脚本再按它更新状态。
    private Long roomId;
    // 所属酒店主键，对应 rooms.hotel_id（外键 → hotels.hotel_id）；查询时来自 rooms 表。
    // 新增/修改房间时必填：RoomServlet 先判空（空则 400），再查 HotelDao.existsById，不存在返回 404。
    private Long hotelId;
    // 所属酒店英文名，来自 JOIN hotels.hotel_name（不是 rooms 表的列）；随 JSON 返回用于接口/后台展示，页面做多语言显示时优先用下面的 hotelNameZh。
    private String hotelName;
    // 所属酒店中文名，来自 JOIN hotels.hotel_name_zh（可为 null）；页面按当前语言选择显示中文名或英文名。
    private String hotelNameZh;
    // 房型分类主键，对应 rooms.category_id（外键 → room_categories.category_id）；新增/修改时必填，RoomServlet 先判空再用 RoomDao.categoryExists 校验，分类不存在返回 404。
    private Long categoryId;
    // 房型分类名，来自 JOIN room_categories.category_name（如豪华大床房）；hotel-detail.jsp 用 msg.data(room.categoryName) 输出，会按当前语言查词典翻译。
    private String categoryName;
    // 房号，对应 rooms.room_number（varchar(20) NOT NULL）；rooms 表有联合唯一索引 (hotel_id, room_number)，同一家酒店内房号不能重复，重复插入会被数据库拒绝并最终返回 500。
    private String roomNumber;
    // 楼层，对应 rooms.floor_number（int NOT NULL）；hotel-detail.jsp 用 msg.fmt('detail.floor', room.floorNumber) 显示；用包装类型 Integer 以便能表示 null（RoomDao 读取时用 rs.wasNull() 防御）。
    private Integer floorNumber;
    // 可住人数上限，对应 rooms.capacity（int NOT NULL）；hotel-detail.jsp 显示最大入住人数，book.jsp 用 c:forEach begin=1 end=${room.capacity} 生成人数下拉选项，下单时 BookingService 也用它校验人数是否超限。
    private Integer capacity;
    // 每晚价格，对应 rooms.price_per_night（decimal(10,2) NOT NULL）；类型 BigDecimal 是精确十进制数，避免 double 计算金额时的舍入误差，RoomDao 用 setBigDecimal 写入。
    // hotel-detail.jsp/book.jsp 显示 ¥${room.pricePerNight}，预订向导脚本用它乘晚数估算总价；真正下单时 BookingService 会按数据库里的价格重新计算，防止前端改价。
    private BigDecimal pricePerNight;
    // 房间面积（平方米），对应 rooms.room_size（int NOT NULL）；hotel-detail.jsp 用 msg.fmt('detail.sqft', room.roomSize) 显示。
    private Integer roomSize;
    // 房间图片地址，对应 rooms.image（varchar(255)，可为 null）；hotel-detail.jsp/book.jsp 在为空时回退到默认 Unsplash 图片，并用 fn:escapeXml(msg.img(...)) 输出到 img 标签。
    private String image;
    // 返回实际展示状态。写入 AUTO 表示解除手动设置，PUT 省略该字段则保留原设置。
    private String roomStatus;
    // 仅由服务端根据账号身份和操作设置，客户端不能通过请求体指定来源。
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String roomStatusSource;
    // 房间设施名称集合，来自 room_amenities JOIN amenities 的 amenity_name，不是 rooms 表的列；hotel-detail.jsp 用 c:forEach items=${room.amenities} 渲染设施标签。
    // 编辑时省略该字段表示保留原设施。查询时由 RoomDao 填充集合。
    private Set<String> amenities;

    // 无参构造器：RoomDao.map() 里先 new RoomDTO() 再逐个 set；Jackson 反序列化 POST/PUT /api/rooms 的请求体时也先用它创建空对象，再按 JSON 字段名调用 setter。
    // 编辑时省略设施字段会保留原设施。显式传空数组表示清空。
    public RoomDTO() {
    }

    // JavaBean 说明：下面这组 getter/setter 都是直接读写字段。Jackson 按 getter 生成 JSON 键（getPricePerNight → pricePerNight），按 setter 接收请求 JSON；JSP EL 的 ${room.roomNumber} 调用 getRoomNumber()，${room.amenities} 调用 getAmenities() 后交给 JSTL c:forEach。
    // 重点记住两个特殊类型：pricePerNight 用 BigDecimal 保证金额精确；amenities 用 Set<String> 且 setter 做了 null 兜底（见下面 setAmenities）。
    public Long getRoomId() {
        return roomId;
    }

    public void setRoomId(Long roomId) {
        this.roomId = roomId;
    }

    public Long getHotelId() {
        return hotelId;
    }

    public void setHotelId(Long hotelId) {
        this.hotelId = hotelId;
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

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public String getRoomNumber() {
        return roomNumber;
    }

    public void setRoomNumber(String roomNumber) {
        this.roomNumber = roomNumber;
    }

    public Integer getFloorNumber() {
        return floorNumber;
    }

    public void setFloorNumber(Integer floorNumber) {
        this.floorNumber = floorNumber;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public BigDecimal getPricePerNight() {
        return pricePerNight;
    }

    public void setPricePerNight(BigDecimal pricePerNight) {
        this.pricePerNight = pricePerNight;
    }

    public Integer getRoomSize() {
        return roomSize;
    }

    public void setRoomSize(Integer roomSize) {
        this.roomSize = roomSize;
    }

    public String getImage() {
        return image;
    }

    public void setImage(String image) {
        this.image = image;
    }

    public String getRoomStatus() {
        return roomStatus;
    }

    public void setRoomStatus(String roomStatus) {
        this.roomStatus = roomStatus;
    }

    public String getRoomStatusSource() {
        return roomStatusSource;
    }

    public void setRoomStatusSource(String roomStatusSource) {
        this.roomStatusSource = roomStatusSource;
    }

    @JsonIgnore
    public boolean isBookingBlocked() {
        return BookingRules.blocksNewBookings(roomStatus, roomStatusSource);
    }

    public Set<String> getAmenities() {
        return amenities;
    }

    // 仅当调用方明确传入设施清单时才替换，传空数组则清空。
    public void setAmenities(Set<String> amenities) {
        this.amenities = amenities == null ? new LinkedHashSet<>() : amenities;
    }
}
