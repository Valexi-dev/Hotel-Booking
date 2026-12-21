package com.luxury.hotel.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 优惠活动展示对象，字段结构与原 Spring Boot 接口一致。
 * status 可能在读取时按日期推导为 UPCOMING / EXPIRED，其余情况沿用数据库存储值。
 */
// 【文件导读】PromotionDTO 是优惠活动的展示对象，同时也被管理员表单当作新增/修改请求体使用，对应 promotions 表（promotion_id、title、discount_percentage、start_date、end_date、status）。
// 数据来源：PromotionService.map(ResultSet) 把表列映射进来，并根据服务器当天日期实时推导展示状态：开始日在今天之后显示 UPCOMING，结束日在今天之前显示 EXPIRED，其余沿用数据库存的 status；这种推导只影响页面和接口看到的值，不会写回数据库（只有 verifyPromoCode 发现已过期时才会 UPDATE 成 EXPIRED）。
// 谁在读它：① 管理员后台 /admin：ViewServlet.adminDashboard() 调 getAllPromotions() 放进 request 属性 promos，admin-dashboard.jsp 用 JSTL 循环显示标题、折扣百分比、起止日期、状态徽章，并用 ${msg.json(p)} 把每条活动塞进 script 标签；admin-dashboard.js 点编辑时读取这份 JSON 回填弹窗，提交时把 title 转大写、discountPercentage 转数字后发 POST/PUT /api/promotions，PromotionServlet 校验 ADMIN 后用 readJson 反序列化回本类交给 PromotionService。② 顾客预订 /book 第 3 步：booking-wizard.js 调 GET /api/promotions/verify/{code}，服务端返回校验通过的本类 JSON，向导用 title 和 discountPercentage 显示已应用折扣并重算总价。
public class PromotionDTO {

    // 六个字段都是 private，没有校验注解：管理端新增/修改的合法性（日期先后、折扣范围、标题唯一）主要靠前端表单约束，PromotionService 没有在服务端补这些校验，这是需要如实说明的边界。
    // promotionId：活动主键，对应 promotions.promotion_id（bigint 自增）；后台表格的编辑/删除按钮把它放进 data-entity-id，PUT/DELETE 路径 /api/promotions/{id} 用它定位；新增时由数据库生成，请求体里的值不会被 insert 使用。
    // title：活动标题，对应 promotions.title（varchar(100) NOT NULL）；系统没有单独的优惠码列，促销码就是标题（忽略大小写匹配，verifyPromoCode 用 LOWER(title)=LOWER(?) LIMIT 1）；后台提交前 JS 会把标题转大写；表里 title 没有唯一约束，重复标题可能插入多条，verify 只命中其中一条。
    // discountPercentage：折扣百分比，对应 promotions.discount_percentage（decimal(5,2) NOT NULL），例如 20 表示减 20%；booking-wizard.js 用 base × (1 - discountPercentage / 100) 估算折后价，BookingService.createBooking 用 1 - pct/100 作为乘数精确计算订单总额；服务端 create/update 没有检查必须在 0 到 100 之间。
    // startDate：活动开始日，对应 promotions.start_date（date NOT NULL），LocalDate，JSON 输出 yyyy-MM-dd；verifyPromoCode 用 today.isBefore(startDate) 拦住未开始的活动并返回 400；map 在开始日未到时把 status 推导为 UPCOMING；下单时的 findActivePromotion 不检查这个日期（限制）。
    // endDate：活动结束日，对应 promotions.end_date（date NOT NULL），LocalDate；开始日和结束日当天都算有效（闭区间）；verifyPromoCode 在 today.isAfter(endDate) 时先把数据库 status 改成 EXPIRED 再返回 400；map 在结束日已过时推导为 EXPIRED；同样下单时 findActivePromotion 只看 status 不看日期。
    // status：活动状态，对应 promotions.status（varchar(20) NOT NULL）；数据库常见值是 ACTIVE、EXPIRED，DTO 里还可能出现 map 推导出的 UPCOMING；管理端表单下拉框提供 ACTIVE 和 EXPIRED，新增时若请求体没带 status，PromotionService 默认写 ACTIVE，更新时不带 status 会撞 NOT NULL 报错变成 500；verifyPromoCode 的查询写死 status = 'ACTIVE'，AnalyticsService 的 activePromotions 也只按 LOWER(status) = 'active' 统计。
    private Long promotionId;
    private String title;
    private BigDecimal discountPercentage;
    private LocalDate startDate;
    private LocalDate endDate;
    private String status;

    // getter/setter 遵守 JavaBean 属性命名：属性 promotionId 对应 getPromotionId() 和 setPromotionId()，属性 discountPercentage 对应 getDiscountPercentage()；JSP EL 里 ${p.title}、${p.discountPercentage}、${p.startDate}、${p.endDate}、${p.status} 都会自动调用对应 getter。
    // 响应方向：PromotionServlet 和 admin-dashboard.jsp 的 ${msg.json(p)} 都用 Jackson 按 getter 生成 JSON 键，LocalDate 输出 ISO 日期字符串；折扣百分比是 BigDecimal，输出为 JSON 数字。
    // 请求方向：管理员提交的 JSON 由 Jackson 用无参构造器（编译器自动提供）加 setter 填进本类，日期字符串按 yyyy-MM-dd 解析成 LocalDate；没有 @NotNull 或 @DecimalMin 之类注解，所以 null 日期会让 Service 的 Date.valueOf 抛异常变成 500，属于当前实现的薄弱点。
    public Long getPromotionId() {
        return promotionId;
    }

    public void setPromotionId(Long promotionId) {
        this.promotionId = promotionId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public BigDecimal getDiscountPercentage() {
        return discountPercentage;
    }

    public void setDiscountPercentage(BigDecimal discountPercentage) {
        this.discountPercentage = discountPercentage;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
