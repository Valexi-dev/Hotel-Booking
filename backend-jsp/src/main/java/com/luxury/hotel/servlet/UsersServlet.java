package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.UserDao;
import com.luxury.hotel.dto.UserDTO;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * /api/users/* 接口：管理员查看客户列表、登录用户读取与修改个人资料、管理员删除用户。
 */
// 【文件导读】UsersServlet 是主站「用户接口 /api/users/*」的入口，对应 web.xml 里 usersServlet 的 <url-pattern>/api/users/*</url-pattern>。它负责三件事：管理员查看客户列表、登录用户读取和修改自己的个人资料、管理员删除用户。
// URL 与动作对照：① GET /api/users → 管理员查看全部 CUSTOMER 角色用户（200 JSON 数组，非管理员 403）；② GET /api/users/profile → 当前登录用户读自己的资料（200 UserDTO，未登录 401）；③ PUT /api/users/profile → 当前登录用户改自己的姓名/电话/头像地址（200 合并后的 UserDTO）；④ DELETE /api/users/{id} → 仅 ADMIN 删除用户（成功 204，不存在 404）。其它路径 404。
// 越权防护是重点：/api/users/* 在 AuthorizationRules 里没有特殊限制（已登录即放行），所以「谁能看客户列表」「谁能删用户」必须由本类的 requireAdmin 再判断；而 /profile 系列完全不读取路径或请求体里的用户 id/email，而是用 JwtAuthFilter 从 Bearer 令牌解析出的 authUser.getEmail() 去查当前用户——用户无法通过改参数去改别人的资料。
// 字段更新边界：PUT /profile 只允许改 firstName、lastName、phone、profileImage 四个字段；email、role、status、password 即使写在请求体里也会被忽略（响应里的 email/role/status 取自数据库当前记录）。这防止普通用户把自己改成 ADMIN 或把 status 改成别的值。
// 调用链：customer-dashboard.jsp 的资料表单用 LUX.api('PUT', '/users/profile', payload) 提交 → JwtAuthFilter 解析 Authorization: Bearer 令牌 → AuthorizationRules 放行已登录用户 → BaseApiServlet.service() 分发到 doPut → updateProfile → UserDao.updateProfile 执行 UPDATE users → 返回 UserDTO JSON；页面随后把新值写回 localStorage 的 user 并刷新页面。头像上传走另一个接口 POST /api/users/profile-image（ProfileImageServlet），先拿到图片 URL，再随资料一起提交 profileImage。
// 数据来源与安全：users 表（id、first_name、last_name、email、password、phone、profile_image、role、status）；UserDao.findByEmail 返回内部记录 UserRecord（含 BCrypt 密码哈希，只在服务端用），返回浏览器前一律调用 toDTO() 转成不含密码的 UserDTO。
// 异常口径：数据库 SQLException 在本类包成 ServletException 最终 500；业务参数/权限问题由本类直接写 4xx JSON（writeError 或 writeValidationError）。
// 阅读建议：先看 doGet/doPut 的路由分发，再看三个私有处理方法 listCustomers、getProfile、updateProfile，最后看 requireAdmin。
public class UsersServlet extends BaseApiServlet {

    // userDao：用户表访问对象，在 init() 里用连接池创建一次，之后所有请求共用；它提供 findByEmail（按邮箱查完整记录）、findCustomers（查全部客户）、updateProfile（改资料）、deleteById（删用户）等方法。
    // private 表示只有本类能访问；UserDao 本身无可变字段，每次调用临时借连接，因此多线程共享安全。
    private UserDao userDao;

    // init() 是 Servlet 生命周期回调，Tomcat 创建本 Servlet 实例后、第一个请求前调用一次；@Override 注解表示重写父类 HttpServlet 的 init()，签名写错编译会失败。
    // 从 ServletContext 取 DataSourceListener 放入的连接池并创建 UserDao；连接池为 null 抛 ServletException，让本 Servlet 初始化失败，避免每个请求都空指针。
    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入：把连接池交给 UserDao；本 Servlet 不直接写 SQL，也不保存请求级状态。
        userDao = new UserDao(dataSource);
    }

    // doGet 按 pathInfo 分发两种查询：path 为 null 或 "/" → listCustomers 查客户列表（仅 ADMIN）；path 为 "/profile" → getProfile 读当前登录用户资料；其它路径统一 404 Resource not found。
    // 注意 GET /api/users 需要管理员权限：requireAdmin 在 listCustomers 里先检查，未登录 401、非 ADMIN 403；而 GET /api/users/profile 只要登录（401 表示没带有效令牌）。
    // 为什么列表只查 CUSTOMER：管理员后台的「客户」面板只关心顾客账号，staff 表里的员工账号和 ADMIN 不混进来；UserDao.findCustomers 的 SQL 写死了 WHERE role = 'CUSTOMER'。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // pathInfo 是 /api/users 之后剩下的部分：请求 /api/users 时是 null，/api/users/ 时是 "/"，/api/users/profile 时是 /profile，/api/users/5 时是 /5。本类用它做手写路由。
        String path = request.getPathInfo();
        // 空路径或只有斜杠就是「查用户列表」；这里把处理委托给私有方法 listCustomers，doGet 本身只负责路由，读起来更清楚。
        if (path == null || path.equals("/")) {
            listCustomers(request, response);
        // 路径是 /profile 就走「读个人资料」；注意判断顺序：先判空/根路径，再判 /profile，其余全部 404。
        } else if (path.equals("/profile")) {
            getProfile(request, response);
        } else {
            // GET /api/users/5 这种路径本类没有实现（按 id 查用户只用于内部），统一返回 404 {"message":"Resource not found"}；父类 writeError 只输出 message 一个字段。
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
        }
    }

    // doPut 只实现了一个动作：PUT /api/users/profile 修改当前登录用户资料。path 必须正好等于 /profile（不是 "/profile/"，也不是 null），否则 404 Resource not found。
    // 为什么修改资料用 PUT 而不是 POST：PUT 语义是「用提交的内容替换/更新这个资源」，这里资源就是当前登录者的 profile；请求体是 {firstName, lastName, phone, profileImage}。
    // 越权说明：请求体里的 email、role、status、id 会被忽略；要改的用户由 JWT 里的邮箱决定，所以改不了别人的资料。
    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 先判 path != null 避免空指针；只有 /profile 才进入 updateProfile，其余（包括 PUT /api/users/5）一律 404。
        if (path != null && path.equals("/profile")) {
            updateProfile(request, response);
        } else {
            // PUT 的非 /profile 路径统一 404；这里没有实现「管理员按 id 修改用户」，所以不需要管理员判断。
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
        }
    }

    // doDelete 处理 DELETE /api/users/{id} 删除用户（仅 ADMIN）。校验顺序：路径为空或 "/" → 404 Resource not found → requireAdmin（未登录 401、非 ADMIN 403）→ 把 path.substring(1) 用 Long.parseLong 转数字（失败 400 Invalid user id）→ userDao.deleteById 返回 false 表示没有这个用户 → 404 User not found with id: 数字 → 成功 204 No Content。
    // 为什么先查管理员再解析 id：非管理员连探测「id 格式对不对」都不需要，直接 403；而管理员传了非数字 id 才会得到 400。
    // 删除失败的真实边界：bookings、notifications、favorites、reviews 等表都有外键引用 users.id；如果该用户还有订单、通知、收藏或评价，DELETE 会被数据库外键拒绝并抛 SQLException，最终返回 500。演示中通常只删除没有关联数据的测试账号。
    // 注意路径写法：这里用 path.substring(1) 直接解析，没有像别的 Servlet 那样按 / 拆段校验，所以 /api/users/5/6 会因为 "5/6" 不是数字而得到 400；DELETE /api/users/profile 在管理员调用时也会被当成非法 id 返回 400（非管理员则是 403）。
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 取 /api/users 后面的路径；下面先判空和根路径，因为 DELETE /api/users 没有指定要删谁，按 404 处理（而不是 400）。
        String path = request.getPathInfo();
        // DELETE 没有指定 id 时返回 404 Resource not found，并 return 结束方法；这样后面的 path.substring(1) 不会对 null 或空串操作。
        if (path == null || path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 删除用户只允许 ADMIN：requireAdmin 会写好 401 或 403 的 JSON 响应并返回 false，这里直接 return，不再往下解析 id 或查库。
        if (!requireAdmin(request, response)) {
            return;
        }
        // id 声明成基本类型 long 而不是 Long：这里解析失败会走 catch 直接 return，不会出现「解析成功但值为 null」的情况，所以不需要包装类。
        // Long.parseLong(path.substring(1)) 去掉开头的斜杠后转数字；path 为 /abc 时抛 NumberFormatException，被 catch 住后写 400 Invalid user id。
        long id;
        try {
            id = Long.parseLong(path.substring(1));
        } catch (NumberFormatException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid user id");
            return;
        }
        try {
            // deleteById 返回 boolean：true 表示确实删掉了一行（受影响行数大于 0），false 表示 users 表里没有这个 id → 404，消息 User not found with id: 数字。
            if (!userDao.deleteById(id)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found", "User not found with id: " + id);
                return;
            }
            // 删除成功返回 204 No Content，不写响应体；浏览器脚本 LUX.api 收到 2xx 即视为成功。
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // listCustomers：GET /api/users 的处理方法，只给管理员看客户列表。
    // 步骤：requireAdmin（未登录 401、非 ADMIN 403）→ userDao.findCustomers() 查 role='CUSTOMER' 的用户（按 id 升序，每行转成不含密码的 UserDTO）→ 200 写出 JSON 数组。
    // 为什么返回 UserDTO 而不是 UserRecord：UserRecord 含 BCrypt 密码哈希，只供登录校验在服务端使用；UserDTO 有意不包含密码字段，序列化给浏览器也不会泄露。
    private void listCustomers(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            // 返回的每个元素字段：id、firstName、lastName、email、phone、role、profileImage、status；没有客户时是空数组 []。
            writeJson(response, HttpServletResponse.SC_OK, userDao.findCustomers());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // getProfile：GET /api/users/profile 的处理方法，读取当前登录用户资料。
    // 步骤：取 authUser → 为 null（没带有效 JWT）写 401 Unauthorized → 用 authUser.getEmail() 调 userDao.findByEmail 查库 → 查不到（账号被管理员删了但令牌还没过期）写 404 → 查到则 found.get().toDTO() 去掉密码哈希后 200 返回。
    // 为什么按邮箱查而不是按 id 查：JwtAuthFilter 校验令牌后拿到的是令牌里的 email，再按邮箱从数据库重新查出最新的角色与状态；这样管理员改了角色或删了账号，下一次请求就能立刻生效。
    private void getProfile(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // authUser(request) 是父类方法，读取 JwtAuthFilter 放进 request 属性 authUser 的登录用户（含 id、email、role，不含密码哈希）；JWT 与 Session 不同，它由浏览器每次放在 Authorization: Bearer 头里，服务器不保存会话状态。令牌无效/过期/用户停用时这里是 null。
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        try {
            // Optional 是「可能有值、可能为空」的容器：findByEmail 查到就返回 Optional.of(UserRecord)，查不到返回 Optional.empty()，下面用 isEmpty() 显式处理「用户不存在」。
            // UserDao.UserRecord 是 UserDao 的静态嵌套类，用来装数据库一整行（包含 password 哈希）；只在服务端流转，要返回前端必须转 DTO。
            Optional<UserDao.UserRecord> found = userDao.findByEmail(authUser.getEmail());
            // 查不到当前用户 → 404 Not Found，消息 User not found with email: 邮箱。常见场景：用户拿着还没过期的 JWT，但账号已经被管理员删除。
            if (found.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "User not found with email: " + authUser.getEmail());
                return;
            }
            // toDTO() 把 UserRecord 转成 UserDTO（id、firstName、lastName、email、phone、role、profileImage、status），故意不传 passwordHash；200 写出 JSON。
            writeJson(response, HttpServletResponse.SC_OK, found.get().toDTO());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // updateProfile：PUT /api/users/profile 的处理方法，修改当前登录用户的资料。
    // 步骤：取 authUser（null 401）→ readJson 读请求体 UserDTO（null 400 Validation Failed）→ 按令牌邮箱查当前 UserRecord（查不到 404）→ 对四个可改字段做「请求体为 null 就沿用数据库旧值」的合并 → userDao.updateProfile 执行 UPDATE（同时刷新 updated_at）→ 用合并后的值 + 数据库里的 email/role/status 拼出 UserDTO，200 返回。
    // 为什么要合并旧值：前端可能只提交部分字段（例如只改了头像），如果直接拿请求体覆盖，没传的字段会变成 null 把数据库里的姓名清空；合并后 PUT 也具备「局部更新」的容错效果。注意空字符串 "" 不算 null，会被当成有效值写入（即清空该字段），这是当前实现的实际行为。
    // 页面效果：customer-dashboard.jsp 提交成功后用返回前的 payload 更新 localStorage 里的 user（姓名、电话、头像），弹「资料已更新」toast，500ms 后刷新页面，服务端重新渲染显示最新值。
    private void updateProfile(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 同样从 JWT 过滤器放入的属性里取当前登录用户；没有有效令牌就 401，不会进入资料修改逻辑。
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        // 把请求体反序列化成 UserDTO。UserDTO 是 JavaBean（无参构造 + 私有字段 + getter/setter），Jackson 靠它把 firstName、lastName、phone、profileImage 填进来；请求体里即使带了 role、status、id、email，也只会填进这个临时对象，下面完全不会使用这些字段。
        // 请求体为字面量 null 时返回 null → 400 Validation Failed（errors.request = Request body is required）。
        UserDTO body = readJson(request, UserDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        try {
            // 用令牌里的邮箱查出当前用户的完整记录（含 id、email、role、status 和旧的姓名/电话/头像），作为合并的「底稿」。查不到同样 404。
            Optional<UserDao.UserRecord> found = userDao.findByEmail(authUser.getEmail());
            // 修改资料时同样先按令牌邮箱取当前记录；查不到（账号已被删除）返回 404，不执行 UPDATE。
            if (found.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "User not found with email: " + authUser.getEmail());
                return;
            }
            // Optional.get() 取出 UserRecord（上面已判 isEmpty，安全）；current 是数据库当前值，后面的三元表达式和最终响应里的 email/role/status 都来自它。
            UserDao.UserRecord current = found.get();
            // 三元运算符做字段合并：请求体传了 firstName（非 null）就用新值，没传（null）就沿用数据库旧值。下面 lastName、phone、profileImage 三行是同样的规则。
            // 这样设计的好处：只改电话或只换头像的请求不会把姓名清空；而 role、status、email 根本没有参与合并，所以普通用户无法通过这个接口提权或改邮箱。
            String firstName = body.getFirstName() != null ? body.getFirstName() : current.getFirstName();
            String lastName = body.getLastName() != null ? body.getLastName() : current.getLastName();
            String phone = body.getPhone() != null ? body.getPhone() : current.getPhone();
            String profileImage = body.getProfileImage() != null ? body.getProfileImage() : current.getProfileImage();

            // 执行 UPDATE users SET first_name=?, last_name=?, phone=?, profile_image=?, updated_at=? WHERE id=?；WHERE 用的是数据库查出来的 current.getId()，而不是请求体里的 id，从根上保证只能改自己。
            // 返回值是 void，不检查受影响行数（记录刚查出来一定存在）；写库后重新打开页面时，ViewServlet.prepare() 会重新查库刷新 Session 里的用户快照。
            userDao.updateProfile(current.getId(), firstName, lastName, phone, profileImage);
            // 手工拼出响应 DTO：id、email、role、status 沿用数据库当前值，firstName、lastName、phone、profileImage 用合并后的值；参数顺序对应 UserDTO 的八参构造器 (id, firstName, lastName, email, phone, role, profileImage, status)。
            // 为什么返回完整 DTO 而不是空 204：前端拿到后可以直接更新界面/localStorage，并确认服务端实际保存的值；同时因为不包含密码哈希，可以安全返回。
            writeJson(response, HttpServletResponse.SC_OK, new UserDTO(
                    current.getId(), firstName, lastName, current.getEmail(), phone,
                    current.getRole(), profileImage, current.getStatus()));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // requireAdmin：管理员权限检查助手，给 listCustomers（查客户列表）和 doDelete（删用户）使用。步骤：取 authUser → 为 null 写 401 Unauthorized 返回 false → 角色不是 ADMIN（忽略大小写）写 403 Forbidden 返回 false → 通过返回 true。
    // 为什么必须在本类里再判一次：AuthorizationRules 对 /api/users/* 只要求已登录（走默认放行分支），它不知道「查列表」和「删用户」是管理员操作；如果这里不判，任何登录的顾客都能看到全部客户邮箱或删除别人账号，这就是越权漏洞。
    // 身份来自 JwtAuthFilter 验证过的 Bearer 令牌，请求参数无法伪造角色。
    private boolean requireAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
