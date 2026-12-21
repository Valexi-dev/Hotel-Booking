package com.luxury.hotel.dto;

import java.math.BigDecimal;

/**
 * 支付（POST /api/payments）的请求体。amount 必须与订单总额一致；
 * 选择 UnionPay 时需要额外校验卡号与 CVV 的基本格式。
 */
// 【文件导读】PaymentRequest 是支付接口 POST /api/payments 的请求体，预订向导第 5 步点“确认支付”时由 booking-wizard.js 组装 JSON 提交。
// 前端传什么：bookingId（刚创建或续付的订单号）、amount（用户确认的应付金额，保留两位小数）、paymentMethod（WeChat Pay、Alipay、UnionPay）；选 UnionPay 时还传卡号 cardNumber、CVV、有效期 expiryDate，选微信或支付宝时前端传占位值 cardNumber=SIMULATED-QR、cvv=000、expiryDate 为空串。
// 服务端怎么校验：PaymentServlet.processPayment 先要求已登录（未登录 401），用 readJson 解析本类，请求体为 null 返回 400 errors {request: Request body is required}，再检查 bookingId、amount、paymentMethod 非空（paymentMethod 去空白后不能为空），失败返回 400 Validation Failed 和 errors 明细。PaymentService.processPayment 还会做业务校验：订单必须存在（404）、必须是本人订单（403）、状态必须是 PENDING（400）、入住日不能早于今天（400）、金额必须与数据库订单总额一致（400）、房间不能维修中（400）、日期段不能与别的占位订单冲突（400）、UnionPay 卡号去空白后至少 13 位且 CVV 至少 3 位（400）。
// 校验通过后在同一事务里把订单改为 CONFIRMED、写入或更新支付记录为 COMPLETED、刷新房态并写通知，最后返回 PaymentDTO（HTTP 201）；失败抛 ApiException 由 BaseApiServlet 转成带 message 的 JSON，页面 toast 显示，并保留订单号让用户重试。
public class PaymentRequest {

    // 六个字段都是 private，没有 Bean Validation 注解；必填检查写在 PaymentServlet，业务校验写在 PaymentService，这样任何入口调 Service 都不会绕过。
    // bookingId：要支付的订单号，对应 bookings.booking_id；必填；Service 会加行锁查订单（不存在 404）、比对 authUser.id 与订单 user_id（不是本人 403）、要求 booking_status 为 PENDING（否则 400，防止重复支付或支付已取消订单）。
    // amount：前端确认的支付金额，BigDecimal；必填；Service 用 compareTo 与数据库 bookings.total_amount 比较，数值必须完全相等（900 与 900.00 视为相等），不等返回 400 并提示订单正确金额；真正写进 payments.amount 的是数据库金额而不是这个字段，防止改前端金额少付。
    // paymentMethod：支付方式，String；必填且不能全是空白；Service 先 trim 再写库；页面上传 WeChat Pay、Alipay、UnionPay，服务端只对 UnionPay 做卡信息长度检查，对未知字符串没有白名单拒绝（这是当前实现的简化边界）。
    // cardNumber：银行卡号，仅 UnionPay 使用；微信或支付宝时前端传占位值 SIMULATED-QR；Service 对 UnionPay 会去掉所有空白后检查长度至少 13 位，否则 400 Invalid UnionPay card details submitted.；不校验 Luhn 校验位，不连接银行，也不写入数据库（payments 表没有卡号列）。
    // cvv：卡背面安全码，仅 UnionPay 使用；其他方式传占位值 000；Service 要求非 null 且长度至少 3 位；同样不保存、不记录日志，请求结束即丢弃。
    // expiryDate：卡有效期，前端格式化成 MM/YY 提交；当前 PaymentService 没有读取、校验或保存这个字段（有效期不参与模拟支付校验），保留它是为了和前端表单及原 Spring 版请求结构一致，这是需要如实说明的限制。
    private Long bookingId;
    private BigDecimal amount;
    private String paymentMethod;
    private String cardNumber;
    private String cvv;
    private String expiryDate;

    // 本类没有显式构造器，编译器会生成默认无参构造器；Jackson 用 readJson 反序列化时先 new 空对象，再按 JSON 键调用 setBookingId、setAmount、setPaymentMethod、setCardNumber、setCvv、setExpiryDate。
    // 反过来若把对象放进 request 属性，EL 的 ${paymentRequest.bookingId} 会调用 getBookingId()；不过它只用于接收 JSON 请求，页面并不直接展示。
    // getter/setter 都是简单读写；金额字段 BigDecimal 由 Jackson 从 JSON 数字直接解析，不存在校验或类型转换逻辑，空字段保持 null 交给 Servlet 或 Service 判空。
    public Long getBookingId() {
        return bookingId;
    }

    public void setBookingId(Long bookingId) {
        this.bookingId = bookingId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getCardNumber() {
        return cardNumber;
    }

    public void setCardNumber(String cardNumber) {
        this.cardNumber = cardNumber;
    }

    public String getCvv() {
        return cvv;
    }

    public void setCvv(String cvv) {
        this.cvv = cvv;
    }

    public String getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(String expiryDate) {
        this.expiryDate = expiryDate;
    }
}
