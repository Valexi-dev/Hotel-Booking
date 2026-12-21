package com.luxury.hotel.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 酒店展示对象，字段结构与原 Spring Boot 接口返回的酒店数据保持一致。
 * minPrice 为该酒店所有房间中的最低房价，仅在列表查询时填充。
 */
// 【文件导读】HotelDTO 既是酒店查询的响应对象，也是管理员新增/修改酒店的请求体：它装的是 hotels 表的一行（英文、中文两套字段加联系方式、图片、创建时间），以及列表页要用的最低房价。
// 数据来源：HotelDao.map(ResultSet, withMinPrice) 把 hotels 表列和列表 SQL 的相关子查询列 min_price 映射进来；findAll() 和 search() 会查 min_price，findById() 不查，所以详情页对象里的 minPrice 为 null。
// 谁在读它：① ViewServlet 的 /home、/hotels/{id}、/book、/staff、/admin 把 HotelDTO 或 List<HotelDTO> 放进 request 属性，home.jsp 卡片、hotel-detail.jsp 详情、book.jsp 顶部、admin-dashboard.jsp 酒店表格和编辑 JSON 都用 EL 读取；② HotelServlet 的 GET /api/hotels、/api/hotels/{id} 返回 JSON；③ 管理员表单 admin-dashboard.js 把表单内容组成 JSON 发 POST/PUT /api/hotels，HotelServlet 用 readJson 反序列化回本类交给 HotelDao.insert/update。
// 字段分两类：hotelId、createdAt、minPrice 由服务端或数据库决定，管理员表单不提交；其余字段是双向的展示和编辑字段。
public class HotelDTO {

    // 下面字段都是 private，没有校验注解：管理员新增/修改时的必填约束主要靠前端表单的 required，以及 JS 在英文列为空时用中文列回填；如果绕过页面提交缺少 NOT NULL 列的数据，数据库会报错并由 Servlet 变成 500。
    // hotelId：酒店主键，对应 hotels.hotel_id（bigint 自增）；页面用它拼详情链接 /hotels/${hotel.hotelId}、后台编辑/删除的 data-entity-id 和 /api/hotels/{id}；新增时由数据库生成，请求体里传了也不会被 insert 使用。
    // hotelName、hotelNameZh：英文名和中文名，对应 hotels.hotel_name（NOT NULL）与 hotels.hotel_name_zh（可为 null）；页面用 msg.hotelField(hotel, 'hotelName') 按当前语言选一个，中文缺失时回退英文；管理员表单两个都填，英文为空时 JS 用中文回填。
    // description、descriptionZh：英文和中文介绍，对应 hotels.description、hotels.description_zh（text，可为 null）；hotel-detail.jsp 展示介绍，页面脚本分享时也读 hotel.hotelName 和 hotel.description。
    // address、addressZh：英文/中文地址，对应 hotels.address（NOT NULL）、hotels.address_zh（可为 null）；详情页和预订页顶部显示。
    // city、cityZh：英文/中文城市，对应 hotels.city（NOT NULL，有索引 idx_hotel_city）、hotels.city_zh；首页搜索按城市过滤时会在英文列、中文列和词典翻译之间匹配；后台酒店表单和房型表单的酒店下拉也用到。
    // country、countryZh：英文/中文国家，对应 hotels.country（NOT NULL，有索引 idx_hotel_country）、hotels.country_zh；首页按国家搜索和页面展示用。
    // starRating：星级，Double 包装类型，对应 hotels.star_rating（double，可为 null）；页面显示星级徽章；insert 时若为 null 默认写 5.0，update 时若为 null 显式写 SQL NULL，map 时用 rs.wasNull() 区分没填和 0 星。
    // contactNumber、email：联系电话和邮箱，对应 hotels.contact_number（varchar(20)，可 null）、hotels.email（varchar(100)，可 null）；hotel-detail.jsp 联系方式区块用 c:out 转义输出。
    // image：酒店图片地址，对应 hotels.image（varchar(255)，可 null）；首页卡片和详情页横幅显示，为空时 JSP 回退到 Unsplash 占位图；后台表单可填图片 URL。
    // minPrice：最低房价，BigDecimal；它不是 hotels 表的列，而是列表 SQL 里的相关子查询 (SELECT MIN(r.price_per_night) FROM rooms r WHERE r.hotel_id = h.hotel_id) AS min_price；只有 findAll/search 填它，findById 返回的详情对象里为 null，酒店没有房间时也为 null；home.jsp 先判断 ${hotel.minPrice != null} 再显示起价，后台 insert/update/copy 都不使用它。
    // createdAt：创建时间，对应 hotels.created_at（datetime(6)，可 null）；HotelDao.insert 写入 LocalDateTime.now() 并回填到返回对象，update 不改它；JSON 中按 ISO 格式输出，后台编辑弹窗不使用它。
    private Long hotelId;
    private String hotelName;
    private String hotelNameZh;
    private String description;
    private String descriptionZh;
    private String address;
    private String addressZh;
    private String city;
    private String cityZh;
    private String country;
    private String countryZh;
    private Double starRating;
    private String contactNumber;
    private String email;
    private String image;
    private BigDecimal minPrice;
    private LocalDateTime createdAt;

    // 显式写出的无参构造器：方法体为空，所有字段初始为 null；Jackson 反序列化管理员提交的酒店 JSON 时需要它，先创建空对象再调用各 setter。
    public HotelDTO() {
    }

    // 下面是一长串 getter/setter，模式一致：getXxx() 返回字段、setXxx(值) 赋值；这就是 JavaBean 属性，JSP EL 的 ${hotel.hotelName}、${hotel.minPrice}、${hotel.starRating} 都会自动找到对应的 getter。
    // 作为响应时，HotelServlet 和 JsonUtil 用 Jackson 按 getter 名生成 JSON 键（hotelId、hotelNameZh、minPrice 等），LocalDateTime 输出 ISO 字符串，未赋值字段输出 null；admin-dashboard.jsp 里 ${msg.json(h)} 也是用同一套 Jackson 把整个 DTO 写成 script 标签里的 JSON 供编辑弹窗回填。
    // 作为请求时，Jackson 用无参构造器加 setter 把 JSON 填进对象：字段名必须和属性名一致（例如 hotelNameZh）；因为 JsonUtil 关闭了 FAIL_ON_UNKNOWN_PROPERTIES，前端多传字段不会直接报错，minPrice 这类只读字段即使被传入也不会参与 insert/update。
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDescriptionZh() {
        return descriptionZh;
    }

    public void setDescriptionZh(String descriptionZh) {
        this.descriptionZh = descriptionZh;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getAddressZh() {
        return addressZh;
    }

    public void setAddressZh(String addressZh) {
        this.addressZh = addressZh;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getCityZh() {
        return cityZh;
    }

    public void setCityZh(String cityZh) {
        this.cityZh = cityZh;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getCountryZh() {
        return countryZh;
    }

    public void setCountryZh(String countryZh) {
        this.countryZh = countryZh;
    }

    public Double getStarRating() {
        return starRating;
    }

    public void setStarRating(Double starRating) {
        this.starRating = starRating;
    }

    public String getContactNumber() {
        return contactNumber;
    }

    public void setContactNumber(String contactNumber) {
        this.contactNumber = contactNumber;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getImage() {
        return image;
    }

    public void setImage(String image) {
        this.image = image;
    }

    public BigDecimal getMinPrice() {
        return minPrice;
    }

    public void setMinPrice(BigDecimal minPrice) {
        this.minPrice = minPrice;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
