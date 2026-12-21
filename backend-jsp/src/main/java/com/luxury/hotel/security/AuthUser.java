package com.luxury.hotel.security;

/**
 * 轻量级登录主体对象：由 JwtAuthFilter 校验令牌后放入请求属性 authUser，
 * 供各 Servlet 获取当前用户身份，注意其中不包含密码哈希。
 */
// 【文件导读】AuthUser 是 REST 接口层的“当前登录用户”轻量对象，只装身份与权限需要的 6 个字段，不含密码哈希。
// 产生：JwtAuthFilter.doFilter 解析 Authorization: Bearer 令牌、验签并确认未过期后，用令牌里的邮箱调用 UserAuthDao.findByEmail(email)，从 users 表查出 id、email、role、status、first_name、last_name 构造 AuthUser，放进本次请求的属性 authUser；同时放入 authUserId、authEmail、authRole 三个便捷属性（当前代码里真正被读取的是 authUser）。
// 使用：继承 BaseApiServlet 的接口 Servlet 通过 authUser(request)（读 request 属性 authUser）拿到当前用户，用来判断角色和身份，例如 RoomServlet 的 requireAdmin/requireStaffOrAdmin、UsersServlet 的 requireAdmin 和读取个人资料、ReviewServlet 删除评价要求 ADMIN、BookingServlet 判断是否本人订单；AuthorizationRules 也读同一个 authUser 属性做路由级授权。
// 为什么每个请求都查库：JWT 里只有邮箱和过期时间，角色、启用状态以数据库最新值为准，所以账号被停用或角色被修改后，下一次 /api/* 请求立即生效，不用等令牌过期。
// 放行与失败：JwtAuthFilter 只拦截 /api/*；没带令牌或令牌无效时 authUser 为 null，公开路径（/api/auth/*、/api/health、GET /api/hotels、GET /api/rooms、GET /api/reviews/hotel/、GET /api/bookings/check、GET /api/bookings/availability、GET /api/users/profile-image/）仍可匿名访问，受保护路径由 AuthorizationRules 返回 401；令牌有效但用户被停用或查不到时，authError 记录原因，authUser 仍为 null。
// 不可变：所有字段 private final、没有 setter，对象创建后不能改，避免某段代码悄悄改角色造成越权；它只放在 request 属性里随请求结束销毁，不存 Session，也不会被 Jackson 直接序列化返回给前端。
// 和 ViewUser 的区别：ViewUser 放在 HttpSession 里服务 JSP 页面导航，还带两个 JWT；AuthUser 放在 request 属性里服务 REST 接口鉴权，字段更少、没有令牌。
public class AuthUser {

    // 用户主键，对应 users.id；JSON 里不直接暴露整个对象，但 Servlet 在需要用户 id 时用 getId()（例如判断订单归属）。
    private final Long id;
    // 登录邮箱，对应 users.email，也是 JWT 的 subject；UsersServlet 的 /profile 接口用它重新查库取完整资料。
    private final String email;
    // 系统角色，对应 users.role 枚举 ADMIN/CUSTOMER/STAFF；AuthorizationRules.isAllowed 和各 Servlet 的角色校验都读它。
    private final String role;
    // 名字，对应 users.first_name；放在这里方便 Servlet 直接拿到展示名，目前主要作为身份快照保留。
    private final String firstName;
    // 姓氏，对应 users.last_name；与 firstName 一起构成身份快照。
    private final String lastName;
    // 账号状态，对应 users.status 枚举 ACTIVE/INACTIVE；JwtAuthFilter 在把对象放进请求属性之前已经用 isActive() 检查过，只有 ACTIVE 才会被设置为 authUser。
    private final String status;

    // 全参构造器：唯一的调用方是 UserAuthDao.findByEmail，按查询列顺序 (id, email, role, first_name, last_name, status) 把数据库一行的 6 个字段装进来。
    // 不提供无参构造器，因为它不从 JSON 反序列化，只由 DAO 在服务端构造；字段全是 final，所以必须在构造器里一次赋值。
    public AuthUser(Long id, String email, String role, String firstName, String lastName, String status) {
        this.id = id;
        this.email = email;
        this.role = role;
        this.firstName = firstName;
        this.lastName = lastName;
        this.status = status;
    }

    // 下面 6 个 getter 只读、没有 setter：对象创建后不可修改。它们供 Servlet 和 AuthorizationRules 在 Java 代码里调用（如 authUser.getRole()），不是给 JSP EL 用的；AuthUser 也不会被 Jackson 直接写成 JSON 返回。
    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getStatus() {
        return status;
    }

    // 判断账号是否启用：status 忽略大小写等于 ACTIVE 时返回 true。
    // 为什么把常量 "ACTIVE" 写在前面：如果写成 status.equalsIgnoreCase("ACTIVE")，status 为 null 时会抛空指针；常量在前永远安全。
    // 调用方：JwtAuthFilter 查到用户后执行 found.get().isActive()，被管理员停用的账号即使拿着未过期的令牌也不会被设置为 authUser，受保护接口因此返回 401。
    // 老师可能追问：为什么不在 JWT 里直接存角色和状态？→ 令牌一旦签发就改不了，存进去的话角色变更、账号停用得等令牌过期才生效；每请求查一次 users 表（email 上有唯一索引，很快）换来权限实时生效，这是有意的取舍。
    public boolean isActive() {
        return "ACTIVE".equalsIgnoreCase(status);
    }
}
