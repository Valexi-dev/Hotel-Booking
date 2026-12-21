package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.StaffDTO;
import com.luxury.hotel.service.StaffService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

/**
 * /api/staff/* 接口：员工信息的查询与维护。
 * 权限由 JWT 授权规则限制为 ADMIN，与原 Spring SecurityConfig 的约定一致。
 */
// 【文件导读】StaffServlet 是主站「员工接口 /api/staff/*」的入口，对应 web.xml 里 staffServlet 的 <url-pattern>/api/staff/*</url-pattern>；它把员工查询、新增、修改、删除转交给 StaffService，自己不写 SQL。
// URL 与动作对照：① GET /api/staff → 全部员工 JSON（200）；GET /api/staff/hotel/{hotelId} → 某酒店的员工列表（200）；GET /api/staff/{id} → 单个员工（200，查不到由 Service 抛 404）；② POST /api/staff → 新增员工（201，同时创建 STAFF 登录账号）；③ PUT /api/staff/{id} → 修改员工（200）；④ DELETE /api/staff/{id} → 删除员工及其登录账号（204）。
// 权限怎么来的：本类内部没有再写 requireAdmin，而是由过滤器链负责——JwtAuthFilter 校验 Bearer 令牌并把 AuthUser 放进请求属性，AuthorizationRules.isAllowed 对 /api/staff 及其子路径只放行 ADMIN（未登录 401、非 ADMIN 403）。GET 也不公开，因为 AuthorizationRules 的公开白名单里没有 /api/staff。
// 调用链：admin-dashboard.js 的员工表单用 LUX.api 发 POST/PUT/DELETE 到 /staff... → JwtAuthFilter/AuthorizationRules → BaseApiServlet.service() 分发到本类 doXxx → StaffService（事务内同时操作 staff 表与 users 表，密码用 BCrypt 加密）→ StaffDTO 经 writeJson 变成 JSON 回到页面，页面弹 toast 后整页刷新。
// 为什么员工接口要同步 users 表：员工也要登录 /staff 前台工作台，而登录校验读的是 users 表（邮箱 + BCrypt 密码哈希）；staff 表只保存人事信息（岗位、薪资、所属酒店），不存密码。所以新增员工时 Service 会同时插入一条 role=STAFF、初始密码 staff123 的 users 记录，删除员工时也按邮箱删掉对应账号。
// 数据来源与返回：staff 表 JOIN hotels 取所属酒店名，字段为 staffId、firstName、lastName、email、role、salary、assignedHotelId、assignedHotelName；页面侧 /admin、/staff 由 ViewServlet 直接调 StaffService 放进 request 属性给 JSP 渲染，REST 接口才走本类。
// 异常口径：Service 的 ApiException（邮箱重复 400、酒店不存在 404、员工不存在 404）由父类 BaseApiServlet 统一转成 JSON 错误体；SQLException 在本类被包成 ServletException，最终 500。
// 阅读建议：按 doGet → doPost → doPut → doDelete 顺序读，每个方法都先看路径解析，再看调用了 StaffService 的哪个方法、可能返回哪些状态码；最后看 parseSingleId/parseId。
public class StaffServlet extends BaseApiServlet {

    // staffService：员工业务对象，在 init() 里用连接池构造一次，之后所有请求共用。它内部没有保存单个请求的数据，每次调用临时借连接，所以多请求并发安全。
    // private 表示只有本类能访问；Servlet 是单例的（一个映射只创建一个实例），所有请求线程共享这个字段，因此不要在 Servlet 字段里存与某个用户相关的数据。
    private StaffService staffService;

    // init() 是 Servlet 生命周期回调：Tomcat 创建实例后、第一个请求前调用一次。@Override 注解表示重写父类 HttpServlet 的 init()，写错签名编译会报错。
    // 这里从 ServletContext 取 DataSourceListener 放入的连接池并创建 StaffService；连接池为 null 时抛 ServletException，让本 Servlet 初始化失败，问题在启动日志里就能看到。
    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入：把连接池交给 StaffService，由它负责 staff/users 两张表的查询与事务；本 Servlet 只处理 HTTP 路径和状态码。
        staffService = new StaffService(dataSource);
    }

    // doGet 处理三种查询，按 pathInfo 分流：path 为 null 或 "/" → 全部员工；以 /hotel/ 开头 → 该酒店员工；否则按单段数字 id 查一个员工。成功都是 200 + JSON。
    // 失败情况：/hotel/abc 这种非法酒店 id → 400 Invalid hotel id；/api/staff/abc 或 /api/staff/1/2 → 400 Invalid staff id；单个员工 id 不存在 → StaffService.getStaffById 抛 ApiException(404)，父类转成 404 JSON；数据库异常 → 500。
    // 注意 /hotel/{id} 不校验酒店是否存在：酒店不存在时只是查不到员工，返回 200 + 空数组 []。另外按单段 id 查询与按 /hotel/ 查询靠 startsWith 区分，所以 /hotel/3 不会被误当成员工 id。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // pathInfo 是 /api/staff 之后剩下的部分：/api/staff → null，/api/staff/ → "/"，/api/staff/hotel/2 → /hotel/2，/api/staff/9 → /9。用它区分列表、按酒店、按 id 三种 GET。
        String path = request.getPathInfo();
        try {
            // 没有子路径就是查全部：staffService.getAllStaff() 查 staff JOIN hotels（按 staff_id 升序），返回 List<StaffDTO>，200 写出 JSON 数组；没有员工时是空数组而不是 null。
            if (path == null || path.equals("/")) {
                writeJson(response, HttpServletResponse.SC_OK, staffService.getAllStaff());
                return;
            }
            // 以 /hotel/ 开头表示按所属酒店筛选：截掉 /hotel/ 前缀后交给 parseId 转 Long；解析失败返回 400 Invalid hotel id，成功则调 getStaffByHotelId 返回该酒店员工列表。
            if (path.startsWith("/hotel/")) {
                Long hotelId = parseId(path.substring("/hotel/".length()));
                if (hotelId == null) {
                    writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
                    return;
                }
                writeJson(response, HttpServletResponse.SC_OK, staffService.getStaffByHotelId(hotelId));
                return;
            }
            // 既不是空也不是 /hotel/ 开头，就当作单个员工 id：parseSingleId 只接受一段数字（如 /9），否则 null → 400 Invalid staff id。
            Long staffId = parseSingleId(path);
            if (staffId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid staff id");
                return;
            }
            // 调 getStaffById：内部按 staff_id 查询，查到返回带酒店名的 StaffDTO；查不到抛 ApiException(404, "Staff member not found with id: 数字")，由父类 BaseApiServlet 转成 404 JSON。
            writeJson(response, HttpServletResponse.SC_OK, staffService.getStaffById(staffId));
        // 数据库异常在这里不转 JSON，而是包成 ServletException 向上抛，最终由 BaseApiServlet.service() 的兜底 catch 记日志并返回 500 Internal server error。
        // 为什么所有方法都这么写：SQL 错误细节（表名、约束名）不适合暴露给浏览器；统一走 500，真实堆栈留在服务器日志里。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doPost 处理 POST /api/staff 新增员工。请求体是 admin-dashboard.js 员工表单的 JSON：firstName、lastName、email、role、salary、assignedHotelId。
    // 校验顺序：路径必须是 / 或空（否则 404）→ 读请求体（null 返回 400 Validation Failed）→ StaffService.createStaff：邮箱在 staff 或 users 表已存在返回 400、所属酒店不存在返回 404、成功在同一事务里插入 staff 和 users 账号（role=STAFF、初始密码 staff123 的 BCrypt 哈希）→ 201 + 新员工 JSON。
    // 页面效果：保存成功后弹「员工已创建」toast、弹窗关闭、约 0.6 秒后整页刷新，表格多一行；新员工可用该邮箱 + staff123 登录 /staff 工作台。
    // 如实说明：本类不校验 firstName/lastName/email/salary 是否为空或格式，这些字段在 staff 表是 NOT NULL，缺失时会由数据库抛 SQLException 变成 500；角色是否属于 ADMIN，完全依赖过滤器里的 AuthorizationRules。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 新增只允许 POST /api/staff（pathInfo 为 null 或 "/"）；/api/staff/xxx 这种多余子路径返回 404 Resource not found。
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 用父类 readJson 把 JSON 反序列化成 StaffDTO。StaffDTO 是 JavaBean：私有字段 + 无参构造 + getter/setter，Jackson 按属性名填值，也按 getter 名把返回对象序列化成 JSON（例如 getAssignedHotelId → assignedHotelId）。
        // 请求体字面量 null 时 readJson 返回 null → 下面 writeValidationError 返回 400，JSON 形如 {timestamp,status:400,error:"Validation Failed",errors:{request:"Request body is required"}}。
        StaffDTO body = readJson(request, StaffDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            // createStaff 返回提交后重新查出的完整 StaffDTO（带自增 staffId 和 JOIN 出的 assignedHotelName），这里以 201 Created 写回 JSON。
            // 可能失败：邮箱重复 → 400（父类把 ApiException 转成 {timestamp,status:400,error:"Bad Request",message:...}）；酒店不存在 → 404；数据库异常 → 500。页面 LUX.api 会把 message 抛成 Error，员工表单的 catch 用 toast 显示 e.message。
            writeJson(response, HttpServletResponse.SC_CREATED, staffService.createStaff(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doPut 处理 PUT /api/staff/{id} 修改员工：先解析路径 id（非法 400 Invalid staff id）→ 读请求体（null 400）→ StaffService.updateStaff：员工不存在 404、目标酒店不存在 404、邮箱改成别人已用的 400、成功 UPDATE staff 并返回 200 + 最新 StaffDTO。
    // 如实说明：updateStaff 只更新 staff 表，不同步修改 users 表里登录账号的姓名和邮箱；所以改了员工邮箱后，旧邮箱的登录账号仍存在，删除员工时按 staff.email 删 users 也可能删不到旧账号。这是当前实现的简化。
    // 页面效果：编辑保存成功后弹「员工已更新」toast、关闭弹窗、整页刷新，表格该行显示新值；失败时 toast 显示后端返回的英文 message。
    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 解析 /api/staff/{id} 里的员工 id；/api/staff、/api/staff/abc、/api/staff/1/2 都会得到 null → 400。
        Long staffId = parseSingleId(request.getPathInfo());
        if (staffId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid staff id");
            return;
        }
        // 解析修改请求体；staffId 来自路径、员工新值来自请求体，两者分开：请求体里即使带了 staffId 也不会被使用。
        StaffDTO body = readJson(request, StaffDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            // updateStaff 返回更新后重新查出的 StaffDTO；成功用 200 OK 返回。若员工或酒店不存在，Service 抛 404 ApiException，由父类转成 404 JSON，不会执行到这一行。
            writeJson(response, HttpServletResponse.SC_OK, staffService.updateStaff(staffId, body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doDelete 处理 DELETE /api/staff/{id} 删除员工：解析 id（非法 400）→ StaffService.deleteStaff 在事务里先按 staff_id 查邮箱（查不到抛 404），再删 users 里同邮箱的登录账号，最后删 staff 行 → 成功返回 204 No Content（空响应体）。
    // 为什么删除顺序是先 users 后 staff：两表只靠 email 对应，先查出来的邮箱用来删账号；两条 DELETE 在同一事务里，任一失败都回滚，不会出现「账号删了人事还在」的半成品。
    // 页面效果：管理员确认删除后弹「员工已删除」toast，约 0.6 秒后整页刷新，表格少一行；该员工再用邮箱登录会失败。
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 删除路径同样只接受单段数字 id，非法返回 400 Invalid staff id。
        Long staffId = parseSingleId(request.getPathInfo());
        if (staffId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid staff id");
            return;
        }
        try {
            // deleteStaff 返回 void；员工不存在时内部抛 ApiException(404)，由父类写成 404 JSON，所以这里不用判断返回值。成功时下面 setStatus(204)。
            staffService.deleteStaff(staffId);
            // 204 No Content 表示删除成功且无响应体；浏览器脚本 LUX.api 收到 2xx 后返回 null，页面据此弹成功 toast。
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // parseSingleId：解析 /9 这种单段路径为 Long。path 为 null、长度小于 2 或正好是 "/" 都返回 null；substring(1) 去掉开头斜杠后按 / 拆分，必须恰好 1 段；最后调用 parseId 转数字。
    // 限制段数是为了拒绝 /hotel/2、/1/2 这类多段路径，避免它们被误当成员工 id。
    private Long parseSingleId(String path) {
        if (path == null || path.length() < 2 || path.equals("/")) {
            return null;
        }
        String[] segments = path.substring(1).split("/");
        if (segments.length != 1) {
            return null;
        }
        return parseId(segments[0]);
    }

    // parseId：Long.parseLong(value) 解析失败（非数字、空串、超出范围）会抛 NumberFormatException，这里捕获并返回 null，让调用方统一回 400，而不是让异常冒泡成 500。
    // 返回包装类 Long 才能用 null 表达「解析失败」；基本类型 long 没有 null。
    private Long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
