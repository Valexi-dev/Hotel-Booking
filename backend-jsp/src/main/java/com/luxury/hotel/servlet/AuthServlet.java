package com.luxury.hotel.servlet;

import com.luxury.hotel.config.AppConfig;
import com.luxury.hotel.dao.UserDao;
import com.luxury.hotel.dto.AuthResponse;
import com.luxury.hotel.dto.LoginRequest;
import com.luxury.hotel.dto.RefreshRequest;
import com.luxury.hotel.dto.RegisterRequest;
import com.luxury.hotel.security.JwtUtil;
import com.luxury.hotel.util.ValidationUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.mindrot.jbcrypt.BCrypt;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * /api/auth/* 接口：负责注册、登录、刷新令牌与登出。
 * 密码使用 BCrypt 加密存储与校验；登录成功后签发 access token 与 refresh token。
 */
// 【文件导读】AuthServlet 是主站认证接口 /api/auth/* 的入口，对应 web.xml 里 authServlet 的映射；它只处理四件事：注册、登录、刷新令牌、登出。
// URL 与动作对照：POST /api/auth/register 注册（默认 CUSTOMER 角色）；POST /api/auth/login 用邮箱+密码登录并签发一对 JWT；POST /api/auth/refresh 用刷新令牌换新的访问令牌；POST /api/auth/logout 返回登出成功消息；GET 或其它方法一律 405。
// 调用链：/api/auth/* 在 AuthorizationRules 里被列为公开路径（不需要登录），但请求仍会先经过 JwtAuthFilter（它只是不拦截）；然后进入本 Servlet 的 doPost，按 pathInfo 用 switch 分发到 register/login/refresh/logout。
// 数据来源：请求体 JSON 由 BaseApiServlet.readJson 用 Jackson 解析成 RegisterRequest / LoginRequest / RefreshRequest；用户数据通过 UserDao 读写 users 表；令牌由 JwtUtil 用 AppConfig 里的密钥和过期时间签发。
// 返回给谁：所有响应都是 JSON。登录/刷新成功返回 AuthResponse（accessToken、refreshToken、email、role、firstName、lastName、userId、phone、profileImage）；页面侧的 /login、/register 表单提交走的是 ViewServlet，不是本类，但复用同一套 ValidationUtil、UserDao 和 JwtUtil。
// 和 Session 的区别：本类签发的 JWT 保存在浏览器 localStorage 里，每次请求由 app.js 放进 Authorization: Bearer 头，服务器不保存登录状态；页面导航用的 Session（ViewUser）则由 ViewServlet 在登录时另行建立。
// 阅读建议：先看 doPost 的路由表，再按 register → login → refresh → logout 的顺序读。
public class AuthServlet extends BaseApiServlet {

    // 角色白名单：Set 是不允许重复的集合，Set.of(...) 创建一个不可变的三元素集合，contains 判断传入角色是否合法。
    // 为什么要有白名单：users.role 是 MySQL 枚举列 enum('ADMIN','CUSTOMER','STAFF')，乱传角色会让 INSERT 报错，提前用白名单拦成 400 更友好。
    // 如实说明：这个白名单允许 ADMIN/STAFF/CUSTOMER，也就是说直接调 REST 注册接口并传 role 可以创建管理员或员工账号；页面 /register 表单则在 ViewServlet 里写死 CUSTOMER。答辩时如果被问到权限，可以指出这是当前实现的真实边界。
    private static final Set<String> ROLES = Set.of("ADMIN", "CUSTOMER", "STAFF");

    // userDao 和 jwtUtil 都是 private（只有本类能用），在 init() 里初始化后由所有请求线程共享；它们本身无请求级状态（UserDao 只持有连接池，JwtUtil 只持有密钥与过期时间），所以并发安全。
    // 为什么不在字段声明处直接 new：Servlet 实例由 Tomcat 在第一次请求前创建并调用一次 init()，那时才能从 ServletContext 拿到连接池；这也是「构造器注入」的手工版本——依赖由外部传入，而不是类内部自己创建。
    private UserDao userDao;
    private JwtUtil jwtUtil;

    // init() 是 Servlet 的生命周期方法，Tomcat 在创建 AuthServlet 实例后、处理第一个请求前调用一次；这里准备 UserDao 和 JwtUtil，之后每个请求复用它们。
    // 如果抛 ServletException，Tomcat 会把该 Servlet 标记为不可用，后续访问 /api/auth/* 会得到 500，等于启动阶段就暴露配置问题。
    @Override
    public void init() throws ServletException {
        // 从 ServletContext 取 DataSourceListener 启动时放入的连接池，强制转换成 DataSource；为 null 说明连接池没建起来，直接抛异常，避免后面每个请求都空指针。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 把连接池交给 UserDao，UserDao 内部用 JDBC 查 users 表（findByEmail、existsByEmail、insert）。
        userDao = new UserDao(dataSource);
        // 用 AppConfig 的统一配置创建 JWT 工具：jwtSecret() 是签名密钥（可被环境变量 JWT_SECRET 覆盖），jwtExpirationMs() 默认 86400000 毫秒即 24 小时（访问令牌有效期），jwtRefreshExpirationMs() 默认 604800000 毫秒即 7 天（刷新令牌有效期）。
        jwtUtil = new JwtUtil(AppConfig.jwtSecret(), AppConfig.jwtExpirationMs(), AppConfig.jwtRefreshExpirationMs());
    }

    // 只允许 POST：用 GET 访问 /api/auth/login 之类的地址会得到 405 Method not allowed 的 JSON，而不是 404；显式重写 doGet 是为了给出统一的 JSON 错误格式（父类默认 405 是 HTML 错误页）。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method not allowed");
    }

    // doPost 处理所有 POST /api/auth/* 请求：先取 pathInfo（去掉 /api/auth 后剩下的部分，例如请求 /api/auth/login 时 pathInfo 是 /login，请求 /api/auth 本身时为 null）。
    // path == null 或不在四个已知子路径里都返回 404 Resource not found；switch 的箭头写法每个 case 直接调用对应私有方法，处理完自动跳出，不需要 break。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // pathInfo 是「通配符 * 匹配掉的部分」：web.xml 把 /api/auth/* 映射给本 Servlet，所以 /api/auth/register 的 pathInfo 是 /register；用它来区分同一 Servlet 下的不同动作，是 JSP/Servlet 时代常见的手写路由方式。
        String path = request.getPathInfo();
        // 访问 /api/auth（没有尾部子路径）时 getPathInfo() 返回 null，这里直接 404，避免 switch(null) 抛空指针变成 500。
        if (path == null) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 四个分支对应四个动作，下面在每个 case 前说明它的 URL、请求体、成功响应和失败状态码。
        switch (path) {
            // POST /api/auth/register：请求体 JSON 形如 {firstName, lastName, email, password, phone, role?}；成功返回 201 {message: User registered successfully!}；校验失败 400（Validation Failed + errors）；邮箱已存在 400；角色不在白名单 400；数据库异常 500。
            case "/register" -> register(request, response);
            // POST /api/auth/login：请求体 {email, password}；成功 200 返回 AuthResponse（两个 token + 用户资料）；参数不合法 400；邮箱不存在或密码错误 401；账号被停用 403；数据库异常 500。
            case "/login" -> login(request, response);
            // POST /api/auth/refresh：请求体 {refreshToken}；成功 200 返回新的 accessToken 和原 refreshToken；缺少令牌 400；令牌签名不对或过期 401；令牌对应的用户已被删除 401。
            case "/refresh" -> refresh(request, response);
            // POST /api/auth/logout：不需要请求体，固定返回 200 {message: You have been logged out successfully!}。因为 JWT 是无状态的，服务端没有会话表可以删，这个接口只是给前端一个统一响应；真正清掉身份是前端收到后把 localStorage 里的 user 和 token 删除，页面侧的退出则走 ViewServlet 的 GET /logout 销毁 Session。
            case "/logout" -> logout(response);
            // 其他子路径（例如 /api/auth/foo）返回 404 Resource not found。
            default -> writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
        }
    }

    // register：处理注册。参数 request/response 是本次请求和响应；返回 void，结果直接写进 response。
    // 步骤：解析 JSON → 判空并用 ValidationUtil 校验字段 → 确定并检查角色 → 查邮箱是否已注册 → BCrypt 加盐哈希密码 → 写入 users 表 → 返回 201。
    // 异常：校验失败、邮箱重复、角色非法都写 400 JSON；SQL 异常里 SQLIntegrityConstraintViolationException（唯一索引冲突）也按邮箱重复处理，其它 SQLException 抛给基类变 500。
    private void register(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 把请求体 JSON 读成 RegisterRequest。字段名要和 DTO 属性一致（firstName、lastName、email、password、phone、role）；如果请求体不是合法 JSON，readJson 会抛 IOException，最终被 BaseApiServlet 统一成 500。
        RegisterRequest body = readJson(request, RegisterRequest.class);
        // body 为 null 时（请求体字面量是 null）给一个 request 字段的错误；否则调用 ValidationUtil.validate(body) 检查名字、姓氏、邮箱格式、密码长度（6~40）和手机号长度，返回「字段 → 提示」的 Map。
        // Map.of 返回不可变 Map，这里只是临时装一条错误；ValidationUtil 返回的是 LinkedHashMap，能保持检查顺序。
        Map<String, String> errors = body == null
                ? Map.of("request", "Request body is required")
                : ValidationUtil.validate(body);
        // 只要 errors 非空就返回 400 和 errors 明细，后面的写库一步都不做。
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }

        // 默认角色是 CUSTOMER（普通顾客）；只有请求体显式带了 role 才走下面的分支，先转大写再查白名单。toUpperCase() 不传 Locale，按服务器默认语言环境转换，对 ADMIN/STAFF/CUSTOMER 这类纯英文角色没有影响。
        String role = "CUSTOMER";
        if (body.getRole() != null) {
            role = body.getRole().toUpperCase();
            // 角色不在 ADMIN/CUSTOMER/STAFF 里 → 400 和 Error: Invalid Role specified!，避免写库时 MySQL 枚举列报错。
            if (!ROLES.contains(role)) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Error: Invalid Role specified!");
                return;
            }
        }

        try {
            // 应用层先查一次邮箱是否已注册，重复就返回 400 Error: Email is already in use!，给出明确提示；但并发时两个请求可能同时通过这一步，所以后面还要靠数据库唯一索引兜底。
            if (userDao.existsByEmail(body.getEmail())) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Error: Email is already in use!");
                return;
            }
            // 密码绝不存明文：BCrypt.gensalt() 为这次注册生成一个随机盐，BCrypt.hashpw(明文, 盐) 算出约 60 个字符的不可逆哈希，存进 users.password（varchar(255)）。
            // 为什么要加盐：同一个密码每次注册得到的哈希都不同，攻击者拿到数据库也无法用彩虹表批量反推；校验时用 BCrypt.checkpw 会自动从哈希里取出当初的盐再比对。
            // 老师可能追问：为什么不用 MD5/SHA？答：它们速度太快、无盐，容易被暴力破解；BCrypt 故意设计得慢，并能调节计算成本。
            String hash = BCrypt.hashpw(body.getPassword(), BCrypt.gensalt());
            // 把姓名、邮箱、哈希、电话、角色写入 users 表；UserDao.insert 的 SQL 会把 status 写成 ACTIVE、created_at/updated_at 写成当前时间。注意这里写入的是哈希而不是明文密码。
            userDao.insert(body.getFirstName(), body.getLastName(), body.getEmail(), hash,
                    body.getPhone(), role);
            // 注册成功返回 HTTP 201 Created 和 {message: User registered successfully!}；注意注册接口不会自动登录、也不返回 token，需要再调 /api/auth/login。
            writeJson(response, HttpServletResponse.SC_CREATED, Map.of("message", "User registered successfully!"));
        // SQLIntegrityConstraintViolationException 是 SQLException 的子类，表示违反约束，这里对应 users.email 上的唯一索引（UK6dotkott2kjsp8vw4d0m25fb7）。
        // 为什么单独接它：并发注册时两个请求可能都通过了 existsByEmail 检查，后插入的那个会被数据库拒绝；这里转成和普通重复一样的 400 提示，而不是让用户看到 500。
        } catch (SQLIntegrityConstraintViolationException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Error: Email is already in use!");
        // 其它数据库异常（连接断开、SQL 语法或超时等）不在本方法里伪装成业务错误，而是包成 ServletException 抛出，由 BaseApiServlet 记录日志并返回 500 Internal server error。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // login：处理登录。步骤：解析 JSON → 校验邮箱格式和密码非空 → 按邮箱查用户 → 用 BCrypt 比对密码 → 检查账号是否 ACTIVE → 签发访问令牌和刷新令牌 → 返回 AuthResponse。
    // 安全细节：邮箱不存在和密码错误返回完全相同的 401 Invalid email or password，不告诉调用方「这个邮箱存在但密码错了」，避免被用来枚举已注册账号。
    // 失败状态码：400 参数不合法；401 邮箱或密码错误；403 账号被停用；500 数据库异常或密码哈希数据损坏（IllegalArgumentException 会被转成 401）。
    private void login(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 把请求体读成 LoginRequest，只含 email 和 password 两个字段；多余字段会被 JsonUtil 的 FAIL_ON_UNKNOWN_PROPERTIES=false 忽略。
        LoginRequest body = readJson(request, LoginRequest.class);
        // 判空后交给 ValidationUtil.validate(LoginRequest)：邮箱必填且格式正确，密码只要求非空；这里的错误 Map 也是字段名 → 提示。
        Map<String, String> errors = body == null
                ? Map.of("request", "Request body is required")
                : ValidationUtil.validate(body);
        // 校验不通过返回 400 Validation Failed 和 errors 明细。
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }

        try {
            // Optional<UserDao.UserRecord> 是 Java 用来表达「可能查到、也可能查不到」的容器：查到了是 Optional.of(记录)，没查到是 Optional.empty()，避免直接返回 null 让调用方忘记判空。
            // UserRecord 是 UserDao 里的内部类，装的是 users 表完整一行（包含 password 哈希、role、status），只在服务端内部使用，不会直接序列化给前端。findByEmail 按邮箱精确匹配，users.email 有唯一索引。
            Optional<UserDao.UserRecord> found = userDao.findByEmail(body.getEmail());
            // 两个失败条件合并成一个 401：① found.isEmpty() 表示邮箱不存在；② BCrypt.checkpw(明文, 数据库哈希) 返回 false 表示密码不对。|| 是短路或，左边为真时不会再去调用 checkpw。
            // 为什么不在错误信息里区分：防止攻击者用登录接口试探某个邮箱是否注册过。
            if (found.isEmpty() || !BCrypt.checkpw(body.getPassword(), found.get().getPasswordHash())) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid email or password");
                return;
            }
            // 前面已经确认 found 有值，这里 get() 安全地取出 UserRecord；如果没判 isEmpty 就 get()，Optional 为空时会抛 NoSuchElementException。
            UserDao.UserRecord user = found.get();
            // users.status 是 enum('ACTIVE','INACTIVE')，isActive() 判断是否等于 ACTIVE（忽略大小写）。被管理员停用的账号即使密码正确也不让登录，返回 403 Account is inactive，前端可据此提示联系管理员。
            if (!user.isActive()) {
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "Account is inactive");
                return;
            }

            // JWT（JSON Web Token）可以理解成一张服务器签过名的电子通行证：把邮箱作为 subject、签发时间和过期时间写进载荷，再用密钥签名；服务器不保存它，下次请求只要验签通过且没过期就认。
            // 为什么不用 Session：REST 接口可能被页面脚本、React 对照版或其它客户端调用，JWT 放在 Authorization 头里跨请求携带，服务端无状态、易水平扩展；Session 则依赖 Cookie 里的 JSESSIONID，主要用于 JSP 页面导航。
            // 访问令牌默认 24 小时过期，短一些是为了降低泄露后的风险；过期后前端用刷新令牌换新的。
            String accessToken = jwtUtil.generateAccessToken(user.getEmail());
            // 刷新令牌同样以邮箱为 subject，但过期时间更长（默认 7 天）。它只在 /api/auth/refresh 使用，不拿去访问业务接口；前端把两个令牌都存在 localStorage 的 user 对象里。
            String refreshToken = jwtUtil.generateRefreshToken(user.getEmail());
            // 登录成功返回 200 和 AuthResponse，JSON 字段为 accessToken、refreshToken、email、role、firstName、lastName、userId、phone、profileImage；页面脚本拿到后存进 localStorage，后续请求带 Bearer 令牌。
            writeJson(response, HttpServletResponse.SC_OK, buildAuthResponse(user, accessToken, refreshToken));
        // 查库失败（连接池拿不到连接、查询超时等）包成 ServletException 交给基类，返回 500。
        } catch (SQLException e) {
            throw new ServletException(e);
        // BCrypt.checkpw 在数据库里存的哈希格式不对时（例如被手工改成明文、长度不够）会抛 IllegalArgumentException。这里记错误日志并仍然返回 401 Invalid email or password，避免把内部数据损坏暴露成 500 堆栈，也避免登录流程卡死。
        } catch (IllegalArgumentException e) {
            log.error("Invalid password hash for user", e);
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid email or password");
        }
    }

    // refresh：用刷新令牌换新的访问令牌。步骤：解析 JSON → 校验 refreshToken 非空 → 用 JwtUtil.validate 验签和检查过期 → 从令牌 subject 取出邮箱 → 确认用户仍存在 → 签发新的 accessToken → 返回 AuthResponse。
    // 注意它返回的 refreshToken 是请求里原来的那个，没有做刷新令牌轮换；另外这里只检查用户是否存在，没有像 login 那样再检查 isActive（被停用用户的旧刷新令牌在过期前仍可换到访问令牌，但 JwtAuthFilter 每次会查库并检查 isActive，所以访问业务接口仍会被拒）。
    // 失败状态码：400 缺少 refreshToken；401 令牌无效/过期或用户已被删除；500 数据库异常。
    private void refresh(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 把请求体读成 RefreshRequest，只有一个 refreshToken 字段。
        RefreshRequest body = readJson(request, RefreshRequest.class);
        // 判空后用 ValidationUtil.validate(RefreshRequest) 检查 refreshToken 是否为空；这里只做非空检查，令牌内容是否有效由下面的 jwtUtil.validate 判断。
        Map<String, String> errors = body == null
                ? Map.of("refreshToken", "Refresh token is required")
                : ValidationUtil.validate(body);
        // 缺少 refreshToken 返回 400 Validation Failed。
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }

        String token = body.getRefreshToken();
        // JwtUtil.validate 内部调用 parse：用同一个密钥验签、检查过期时间，签名不对、被篡改或已过期都会返回 false（它把 JwtException 和 IllegalArgumentException 吞掉转成 false）。失败返回 401 Invalid or expired refresh token，前端 app.js 收到后会清掉本地用户并让用户重新登录。
        if (!jwtUtil.validate(token)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired refresh token");
            return;
        }

        try {
            // 验签通过后取出令牌的 subject，也就是登录时放进去的邮箱。
            String email = jwtUtil.getEmail(token);
            Optional<UserDao.UserRecord> found = userDao.findByEmail(email);
            // 令牌本身有效，但邮箱对应的用户可能已经被管理员删除；查不到同样按 401 Invalid or expired refresh token 处理，不泄露「令牌有效但用户不存在」这种细节。
            if (found.isEmpty()) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired refresh token");
                return;
            }
            String accessToken = jwtUtil.generateAccessToken(email);
            // 刷新成功返回 200：新的 accessToken + 原来的 refreshToken + 用户资料（来自数据库最新记录），前端 LUX.refresh 会把它们合并回 localStorage。
            writeJson(response, HttpServletResponse.SC_OK, buildAuthResponse(found.get(), accessToken, token));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // logout：只写一个 200 JSON 消息。JWT 是无状态的，服务端没有可作废的令牌表，也没有黑名单，所以这个接口不改变任何服务器状态；浏览器端清除 localStorage 里的令牌即可。
    // 和页面退出区分：JSP 导航栏的退出链接是 GET /logout，由 ViewServlet 销毁 Session 并重定向首页；那个流程不会调用本接口。
    private void logout(HttpServletResponse response) throws IOException {
        writeJson(response, HttpServletResponse.SC_OK, Map.of("message", "You have been logged out successfully!"));
    }

    // buildAuthResponse 把数据库记录和两个令牌组装成 AuthResponse。注意它只挑展示需要的字段，没有把 passwordHash 放进去——给前端的响应里永远不能出现密码哈希。
    // 返回的 AuthResponse 由 writeJson 用 Jackson 序列化，字段名来自 getter：getUserId → userId、getProfileImage → profileImage 等。
    private AuthResponse buildAuthResponse(UserDao.UserRecord user, String accessToken, String refreshToken) {
        return new AuthResponse(
                accessToken,
                refreshToken,
                user.getEmail(),
                user.getRole(),
                user.getFirstName(),
                user.getLastName(),
                user.getId(),
                user.getPhone(),
                user.getProfileImage()
        );
    }
}
