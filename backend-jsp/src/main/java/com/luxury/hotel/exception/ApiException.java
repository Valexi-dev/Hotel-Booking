package com.luxury.hotel.exception;

/**
 * 业务异常：携带希望返回给前端的 HTTP 状态码与错误信息，
 * 由 Servlet 统一捕获后转成 JSON 错误响应，无需每个方法重复处理。
 */
// 【文件导读】ApiException 是主站 REST 接口层统一的「业务异常」：哪里发现请求不合法（未登录、不是本人、状态不对、找不到），就 throw new ApiException(状态码, 提示语)。
// 谁抛它：PaymentService（401/403/404/400）、PromotionService（404/400）、BookingService 等 Service 层；
// 谁接它：所有 API Servlet 的基类 BaseApiServlet.service() 用 catch (ApiException e) 统一捕获，
// 转成 {timestamp, status, error, message} 结构的 JSON 错误响应，HTTP 状态码就是构造时传的 status，message 原样给前端 toast 显示。
// 因为所有 API 都经过 BaseApiServlet，业务代码里就不用在每个方法里重复写 try/catch 和 response 输出。
// 继承 RuntimeException（运行时异常，也叫非受检异常）：方法签名不需要写 throws ApiException，调用方想处理就 try/catch，不想处理就让它一路冒泡到 BaseApiServlet。
// 如果继承的是受检异常（如 SQLException），每个中间方法都得声明 throws，业务代码会变得很啰嗦；
// 同时它又能被 Service 事务里的 catch (SQLException | RuntimeException e) 一起接住，从而触发回滚。
public class ApiException extends RuntimeException {

    // status 是希望返回给浏览器的 HTTP 状态码，用 final 修饰表示创建后不可改：
    // 400 参数或业务规则不对（金额不符、状态不是 PENDING）、401 未登录、403 没权限（不是本人订单）、404 找不到（订单或活动不存在）。
    private final int status;

    // 构造器：先调用 super(message) 把提示语交给父类 RuntimeException 保存，之后 getMessage() 能取到；再保存状态码。
    // 例：throw new ApiException(403, You can only pay for your own bookings.) → 前端收到 HTTP 403 和这条 message。
    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    // 读取状态码；BaseApiServlet 用它设置 HTTP 状态，并用它换出 Bad Request / Not Found 等原因短语。
    public int getStatus() {
        return status;
    }
}
