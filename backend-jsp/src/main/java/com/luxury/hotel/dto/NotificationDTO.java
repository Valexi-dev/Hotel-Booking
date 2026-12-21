package com.luxury.hotel.dto;

import java.time.LocalDateTime;

/**
 * 站内通知展示对象，字段结构与原 Spring Boot 接口保持一致；
 * readStatus 为 true 表示已读。
 */
// 【文件导读】NotificationDTO 是一条站内通知的展示对象，对应 notifications 表的一行，用来在导航栏铃铛和通知接口里显示谁收到了什么消息、读没读。
// 数据来源：NotificationDao.map(ResultSet) 把 SELECT notification_id, user_id, title, message, read_status, created_at 的结果行转成本对象；通知本身由 BookingService 和 PaymentService 在业务流程里写入 notifications 表（下单、支付、状态变化、取消退款等）。
// 谁在读它：① ViewServlet.prepare() 每次渲染页面前调 notificationDao.findByUserId(当前用户) 得到 List<NotificationDTO>，放进 request 属性 notifications，同时统计 readStatus 为 false 或 null 的条数放进 unreadCount；navbar.jspf 用 JSTL c:forEach 只渲染未读通知，铃铛红点显示 unreadCount。② NotificationServlet 的 GET /api/notifications/user/{userId} 返回 JSON 列表，app.js 每 10 秒轮询并调用 renderNotifications 更新铃铛和下拉列表；PATCH /api/notifications/{id}/read 返回更新后的单条 NotificationDTO；POST /api/notifications/user/{userId}/read-all 不返回列表，只把全部标为已读。
public class NotificationDTO {

    // 六个字段都是 private，没有校验注解；它们是数据库行的只读展示映射，创建通知时用的是 NotificationDao.insert 的参数，不是先构造本对象。
    // notificationId：通知主键，对应 notifications.notification_id（bigint 自增）；页面渲染成 data-notif-id，app.js 点击对勾时调用 PATCH /api/notifications/{id}/read，需要它定位记录。
    // userId：接收人 id，对应 notifications.user_id（外键 users.id）；DAO 按它查询某个用户的通知，页面上通常不直接显示，通知文案里也不会输出它。
    // title：通知标题，对应 notifications.title（varchar(100) NOT NULL），例如 New Booking Reservation、Booking Payment Confirmed；页面用 msg.notificationTitle(n.title) 按词典翻译成中文，app.js 也用 LUX.data 翻译标题。
    // message：通知正文，对应 notifications.message（text NOT NULL），包含酒店名、房号、金额等动态内容；页面用 msg.notificationMessage 翻译已知句型，app.js 的 translateNotification 用正则把常见英文句子翻成中文，匹配不到时原样显示英文。
    // readStatus：已读标记，对应 notifications.read_status（bit(1) NOT NULL），DAO 用 rs.getBoolean 读成 true/false；false 表示未读，页面显示红点和加粗样式；虽然数据库不允许 NULL，字段仍用包装类 Boolean，ViewServlet 统计未读时把 null 也当未读，EL 写 ${not n.readStatus} 时 null 也视为 false。
    // createdAt：通知创建时间，对应 notifications.created_at（datetime(6)，可为 null），写入时用 LocalDateTime.now()；DAO 的 ORDER BY created_at DESC 依赖它把最新通知排最前；当前铃铛下拉框只显示标题和正文，不在页面上展示时间，但 JSON 接口会带这个 ISO 时间字段。
    private Long notificationId;
    private Long userId;
    private String title;
    private String message;
    private Boolean readStatus;
    private LocalDateTime createdAt;

    // 这些 getter/setter 遵循 JavaBean 属性命名：属性 readStatus 对应 getReadStatus() 和 setReadStatus()，因为类型是 Boolean 包装类，getter 必须用 get 前缀而不是 is 前缀，否则 EL 的 ${n.readStatus} 可能找不到属性；Jackson 同样按 getReadStatus 生成 JSON 键 readStatus。
    // 在 navbar.jspf 里，${n.notificationId}、${n.title}、${n.message}、${n.readStatus} 分别调用四个 getter；在 app.js 里，接口返回的 JSON 字段 notificationId、title、message、readStatus 就是同一组 getter 名去掉 get 后的结果。
    // setter 只在 NotificationDao.map(rs) 把数据库行装进对象时调用；字段值全部来自数据库，没有计算或格式化，日期转换（Timestamp 转 LocalDateTime）在 DAO 里完成，列为 NULL 时保持 null。
    public Long getNotificationId() {
        return notificationId;
    }

    public void setNotificationId(Long notificationId) {
        this.notificationId = notificationId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Boolean getReadStatus() {
        return readStatus;
    }

    public void setReadStatus(Boolean readStatus) {
        this.readStatus = readStatus;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
