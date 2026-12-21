package com.luxury.hotel.dto;

import java.time.LocalDateTime;

/**
 * 评价展示对象，字段结构与原 Spring Boot 接口一致；
 * 除评价本身外还带上评价人的姓名与头像，便于前端直接渲染。
 */
// 【文件导读】ReviewDTO 既是“评价展示对象”，也是提交评价时的请求体，一物两用；字段结构与原 Spring Boot 接口保持一致。
// 展示链路：酒店详情页 /hotel/{id}（ViewServlet.hotelDetail）调用 ReviewService.getReviewsByHotelId(hotelId)，查询 reviews JOIN users 后把每行映射成 ReviewDTO，放进 request 属性 reviews，hotel-detail.jsp 用 c:forEach 遍历 ${reviews}，渲染评价人姓名、星星（按 rating 循环）、时间和评论内容；公开接口 GET /api/reviews/hotel/{id}（ReviewServlet.doGet）把同一个列表交给 Jackson 序列化成 JSON。
// 提交链路：顾客控制台 /dashboard 的“评价本次入住”弹窗，脚本 POST /api/reviews，请求体 JSON 只带 userId、hotelId、rating、comment；ReviewServlet.doPost 用 readJson 反序列化成 ReviewDTO，交给 ReviewService.submitReview 校验资格并插入 reviews 表，返回 201 和重新查出的完整 ReviewDTO。
// 数据来源：reviews 表（review_id、comment、created_date、rating、hotel_id、user_id）加 JOIN users 表（first_name、last_name、profile_image）；userName 是 Service 里把名和姓用空格拼出来的展示名，数据库里没有这一列。
// 页面实际读了哪些字段：hotel-detail.jsp 读 userFirstName/userLastName/userName（userFirstName 为空时回退 userName）、createdDate、rating、comment；userImage 随 JSON 返回是为了保持与原接口结构一致，当前酒店详情页用姓名首字母画圆形头像，没有直接渲染这个地址。
// 如实说明：DTO 上没有任何校验注解；rating 在库里是 NOT NULL 的 int，comment 允许 NULL；ReviewService 没有校验 rating 是否在 1~5 之间，也没有限制评论长度；userId 取自请求体而不是 JWT 里的登录用户，Servlet 只检查请求已登录，没有比对 userId 与登录者是否一致（前端弹窗默认给 5 星）。
public class ReviewDTO {

    // 评价主键，对应 reviews.review_id（自增）；查询时由 ReviewService.map 从结果集填入，提交评价时前端不传、由数据库生成；响应 JSON 键名 reviewId。
    // hotel-detail.jsp 目前不显示它；管理员删除评价的接口 DELETE /api/reviews/{id} 用的是 URL 路径里的 id。
    private Long reviewId;
    // 评价人主键，对应 reviews.user_id（外键指向 users.id）；查询时来自 reviews 表，提交时由前端从 localStorage 里的 LUX.user().userId 传入。
    // ReviewService.submitReview 用它判断“该用户在该酒店是否有 COMPLETED 订单”，并写入 reviews.user_id。
    private Long userId;
    // 评价人展示全名，不是数据库列：ReviewService.map 用 first_name + 空格 + last_name 拼出来；JSON 键名 userName。
    // hotel-detail.jsp 在 userFirstName 为空（例如姓名为空）时用 ${r.userName} 作为回退显示名。
    private String userName;
    // 评价人的名，来自 JOIN users.first_name；JSON 键名 userFirstName。
    // hotel-detail.jsp 用它和 userLastName 调用 msg.name(...) 按当前语言拼显示名（中文/英文姓名顺序不同），所以页面对它判空后才回退 userName。
    private String userFirstName;
    // 评价人的姓，来自 JOIN users.last_name；JSON 键名 userLastName，与 userFirstName 一起交给 msg.name(...) 拼姓名。
    private String userLastName;
    // 评价人头像地址，来自 JOIN users.profile_image（varchar(255)，可为 null）；JSON 键名 userImage。
    // 保留它是为了和原 Spring 版接口字段一致，当前酒店详情页模板用姓名首字母做占位头像，没有直接使用这个地址；提交评价时前端传了也会被 Service 忽略。
    private String userImage;
    // 评价所属酒店的主键，对应 reviews.hotel_id（外键指向 hotels.hotel_id）；JSON 键名 hotelId。
    // 提交时前端传入：ReviewService 用它校验“是否在该酒店住过”和“酒店是否存在”，并写入 reviews.hotel_id；查询时用来限定某家酒店的评价列表。
    private Long hotelId;
    // 星级评分，对应 reviews.rating（int NOT NULL）；JSON 键名 rating。
    // hotel-detail.jsp 用 c:forEach begin=1 end=${r.rating} 循环画出对应数量的星星；数据库和 Service 都没有限制 1~5，依赖前端弹窗的 5 星默认值；提交 null 会在 JDBC setInt 时出错。
    private Integer rating;
    // 评价正文，对应 reviews.comment（text，可为 NULL）；JSON 键名 comment，提交时可空。
    // hotel-detail.jsp 用 c:out 转义后输出，避免评论里夹带 HTML 或脚本造成 XSS。
    private String comment;
    // 评价创建时间，对应 reviews.created_date（datetime，可为 NULL）；类型 java.time.LocalDateTime 是 Java 8 的时间类，只表示年月日时分秒、不带时区。
    // 提交时不由前端决定：ReviewService 用服务器当前时间 Timestamp.valueOf(LocalDateTime.now()) 写入；JSON 序列化由 JsonUtil 注册的 JavaTimeModule 输出 ISO 字符串（如 2026-12-21T14:30:00），页面再用 msg.date(...) 按语言格式化；数据库值为 NULL 时映射为 null。
    private LocalDateTime createdDate;

    // JavaBean 说明：下面这组 getter/setter 让 ReviewDTO 能被 Jackson 和 JSP EL 识别——Jackson 按 getter 生成 JSON 键（getReviewId → reviewId、getUserFirstName → userFirstName），反序列化时按 setter 赋值；EL 的 ${r.comment} 实际调用 getComment()。
    // 提交评价 POST /api/reviews 时，JsonUtil 配置了 FAIL_ON_UNKNOWN_PROPERTIES=false，所以前端多传 reviewId、createdDate 等字段不会报错，只是被忽略；Service 实际只读 userId、hotelId、rating、comment 四个字段。
    public Long getReviewId() {
        return reviewId;
    }

    public void setReviewId(Long reviewId) {
        this.reviewId = reviewId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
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

    public String getUserImage() {
        return userImage;
    }

    public void setUserImage(String userImage) {
        this.userImage = userImage;
    }

    public Long getHotelId() {
        return hotelId;
    }

    public void setHotelId(Long hotelId) {
        this.hotelId = hotelId;
    }

    public Integer getRating() {
        return rating;
    }

    public void setRating(Integer rating) {
        this.rating = rating;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public LocalDateTime getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(LocalDateTime createdDate) {
        this.createdDate = createdDate;
    }
}
