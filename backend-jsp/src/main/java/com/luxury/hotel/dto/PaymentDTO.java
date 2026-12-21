package com.luxury.hotel.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付记录展示对象，字段结构与原 Spring Boot 接口一致；
 * paymentStatus 取值：PENDING / COMPLETED / FAILED / REFUNDED。
 */
// 【文件导读】PaymentDTO 是一条支付记录的展示对象，对应 payments 表的一行；系统里的支付是模拟支付，不接真实银行，所以这里记录的是校验通过后写进数据库的支付结果。
// 数据来源：PaymentService.map(ResultSet) 把 SELECT payment_id, booking_id, amount, payment_method, transaction_id, payment_status, payment_date 的结果行映射进来；插入或更新支付记录在 PaymentService.processPayment 和 refundPayment 的事务里完成。
// 谁在读它：① PaymentServlet 的 POST /api/payments 成功返回 HTTP 201 和本对象 JSON，booking-wizard.js 把它和刚创建的订单合并，用 transactionId 填收据编号 invoice-ref，并进入完成步骤；② GET /api/payments（仅 ADMIN）返回全部支付列表，GET /api/payments/booking/{bookingId} 按订单查支付，POST /api/payments/{id}/refund 返回退款后的本对象；③ 页面 JSP 并不直接渲染 PaymentDTO，顾客端订单卡片显示的是 BookingDTO 的订单状态。
public class PaymentDTO {

    // 七个字段都是 private，没有校验注解；它们是 payments 表列的只读映射，写入时的校验和金额核对发生在 PaymentService。
    // paymentId：支付主键，对应 payments.payment_id（bigint 自增）；管理员退款接口 /api/payments/{paymentId}/refund 用它定位记录，插入后用 RETURN_GENERATED_KEYS 取回。
    // bookingId：所属订单 id，对应 payments.booking_id（外键 bookings.booking_id，且有唯一索引，所以一笔订单最多一条支付记录）；按订单查支付、退款时联动取消订单都用它。
    // amount：支付金额，对应 payments.amount（decimal(10,2) NOT NULL）；成功支付的金额等于订单的 total_amount，Service 用 compareTo 与前端提交金额比对后再以数据库金额写入；JSON 中是数字，退款通知里显示 ¥ 金额。
    // paymentMethod：支付方式，对应 payments.payment_method（varchar(50) NOT NULL）；前端可选 WeChat Pay、Alipay、UnionPay，Service 先 trim 再写入；数据库列不是枚举，所以服务端没有强制白名单，只有 UnionPay 会额外检查卡号和 CVV 长度。
    // transactionId：模拟交易号，对应 payments.transaction_id（varchar(100)，可为 null，但唯一索引）；Service 用 TXN- 加上 UUID 大写前 12 位生成（形如 TXN-3F2A9C1B-7D4），收据上的 invoice-ref 显示它，数据库唯一索引防止重复。
    // paymentStatus：支付状态，对应 payments.payment_status 枚举 PENDING/COMPLETED/FAILED/REFUNDED；正常支付成功写 COMPLETED，订单取消时 COMPLETED 改 REFUNDED、PENDING 改 FAILED，退款接口要求原状态是 COMPLETED 再改 REFUNDED；营收统计只把 COMPLETED 计入。
    // paymentDate：支付时间，对应 payments.payment_date（datetime(6)，可为 null）；Service 写入 Timestamp.valueOf(LocalDateTime.now())，map 时先判 null 再转 LocalDateTime，JSON 输出 ISO 字符串；AnalyticsService 按它的月份归集近 6 个月营收。
    private Long paymentId;
    private Long bookingId;
    private BigDecimal amount;
    private String paymentMethod;
    private String transactionId;
    private String paymentStatus;
    private LocalDateTime paymentDate;

    // getter/setter 是标准 JavaBean 读写方法：getPaymentId() 对应属性 paymentId，setPaymentStatus() 对应属性 paymentStatus；EL 写 ${payment.paymentStatus}、${payment.amount} 时会自动调用对应 getter。
    // Jackson 序列化时按 getter 生成 JSON 键 paymentId、bookingId、amount、paymentMethod、transactionId、paymentStatus、paymentDate；LocalDateTime 按 ISO 格式输出（例如 2026-12-21T14:30:00），BigDecimal 输出为 JSON 数字。
    // 本类在服务端只通过 PaymentService.map 的 setter 填充，不接收前端 JSON 请求（提交支付用的是 PaymentRequest）；正常从数据库读出的记录 paymentId、bookingId、amount、paymentStatus 都不为空。
    public Long getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(Long paymentId) {
        this.paymentId = paymentId;
    }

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

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public String getPaymentStatus() {
        return paymentStatus;
    }

    public void setPaymentStatus(String paymentStatus) {
        this.paymentStatus = paymentStatus;
    }

    public LocalDateTime getPaymentDate() {
        return paymentDate;
    }

    public void setPaymentDate(LocalDateTime paymentDate) {
        this.paymentDate = paymentDate;
    }
}
