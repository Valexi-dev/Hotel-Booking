package com.luxury.hotel.view;

import java.io.Serializable;

/**
 * 服务端渲染页面使用的登录用户对象，存放在 Session 中。
 * 同时携带 JWT 令牌对，使浏览器端的脚本仍能直接调用原有的 REST API。
 */
// 【文件导读】这是 JSP 主站“服务端会话里的登录用户”模型，只负责装一个已登录用户的资料快照。
// 谁创建它：ViewServlet.createSession() 在登录/注册成功时 new 出来，放进 HttpSession 的 viewUser 属性；
// 之后每次渲染页面，ViewServlet.prepare() 还会用数据库最新资料重新 new 一个替换进去（令牌沿用旧的）。
// 谁使用它：ViewServlet 的页面守卫（isCustomer/isAdmin/isStaff/getDashboardPath），以及所有 JSP 通过 EL 读取，
// 例如 navbar.jspf 的 ${viewUser.dashboardPath}、${viewUser.firstName}，head.jspf 的 data-access-token。
// 数据来源：users 表的 id、email、first_name、last_name、phone、profile_image、role 七列，加上 JwtUtil 现场签发的两个 JWT。
// 为什么要额外放 JWT：页面交互（下单、支付、取消预订、后台增删改）仍然调用原有 /api/* REST 接口，
// 而 REST 接口由 JwtAuthFilter 用 Authorization: Bearer 令牌鉴权；把令牌随页面带给浏览器脚本，
// app.js 会写进 localStorage，这样两套鉴权（Session 管页面、JWT 管接口）就能共存。
// 类声明成 public 表示任何包里的代码都能访问它；implements Serializable 表示“可序列化”——Tomcat 在重启或内存吃紧时
// 可能把 Session 里的对象序列化到磁盘再恢复，放进会话的对象必须实现这个接口。
// 它和 REST 接口返回的 UserDTO 不同：UserDTO 不含令牌，而 ViewUser 额外带着 accessToken/refreshToken 供页面脚本调用接口。
public class ViewUser implements Serializable {

    // 下面九个字段都用 private final 修饰：private 表示只有本类内部能直接访问，外部只能通过公开的 getter 读；
    // final 表示“赋值一次就不可再改”，所以 ViewUser 是只读快照——资料变了不去改旧对象，而是整体 new 一个新的替换。
    // userId：对应 users.id，主键，查预订、查通知时用来拼 user_id 条件。
    // email：对应 users.email（唯一索引），既是登录名，也是 JWT 里保存的 subject。
    // firstName / lastName：对应 users.first_name / last_name，页面问候语、头像旁姓名用。
    // phone：对应 users.phone，个人资料面板回填用。
    // profileImage：对应 users.profile_image，头像地址，可为 null。
    // role：对应 users.role 枚举 ADMIN / CUSTOMER / STAFF，页面守卫靠它判断身份。
    // accessToken / refreshToken：本次登录现场签发的访问令牌与刷新令牌，不存数据库，只随会话和页面带给前端脚本。
    private final long userId;
    private final String email;
    private final String firstName;
    private final String lastName;
    private final String phone;
    private final String profileImage;
    private final String role;
    private final String accessToken;
    private final String refreshToken;

    // 全参构造器：九个参数按字段声明顺序一次性赋值，this.userId 表示“本对象的字段”，用来区分同名的构造参数。
    // 这里故意不提供任何 setter：对象一旦创建就不可变，避免某段代码悄悄改了角色或令牌导致权限混乱。
    // 参数里没有密码哈希，说明连服务端会话层也不会把密码信息带进页面对象。
    public ViewUser(long userId, String email, String firstName, String lastName, String phone,
                    String profileImage, String role, String accessToken, String refreshToken) {
        this.userId = userId;
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
        this.phone = phone;
        this.profileImage = profileImage;
        this.role = role;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
    }

    // 下面是一组 getter，是 JavaBean 的“属性”写法：私有字段 userId 对外暴露的属性名就是 userId，
    // JSP 的 EL 表达式 ${viewUser.userId} 会自动调用 getUserId() 取值（去掉 get、把首字母变小写）；
    // 同理 ${viewUser.email} 调 getEmail()，${viewUser.profileImage} 调 getProfileImage()。
    // EL 也支持方法调用，比如 ${viewUser.isAdmin()} 或 ${msg.name(viewUser.firstName, viewUser.lastName)}。
    public long getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getPhone() {
        return phone;
    }

    public String getProfileImage() {
        return profileImage;
    }

    public String getRole() {
        return role;
    }

    // 三个角色判断方法都用 "ADMIN".equalsIgnoreCase(role) 这种写法：常量在前可以避免 role 为 null 时空指针，
    // equalsIgnoreCase 忽略大小写，万一数据库里存成 admin 也能正确判断。
    // 它们被 ViewServlet 的页面守卫反复调用：例如 /admin 只允许 isAdmin()，/staff 允许 isStaff() 或 isAdmin()，
    // /dashboard 只允许 isCustomer()。注意 EL 里 isAdmin() 对应的属性名是 admin。
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }

    public boolean isStaff() {
        return "STAFF".equalsIgnoreCase(role);
    }

    public boolean isCustomer() {
        return "CUSTOMER".equalsIgnoreCase(role);
    }

    public String getAccessToken() {
        return accessToken;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    // 按角色返回登录后应该去的控制台路径：管理员去 /admin，前台员工去 /staff，其余（顾客）去 /dashboard。
    // 用到两处：navbar.jspf 的“控制台”链接 ${ctx}${viewUser.dashboardPath}；
    // 以及已登录用户再访问 /login 或 /register 时，ViewServlet 直接按这个路径重定向走，避免重复登录。
    public String getDashboardPath() {
        if (isAdmin()) {
            return "/admin";
        }
        if (isStaff()) {
            return "/staff";
        }
        return "/dashboard";
    }
}
