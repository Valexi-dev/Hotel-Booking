package com.luxury.hotel.util;

import com.luxury.hotel.dto.LoginRequest;
import com.luxury.hotel.dto.RefreshRequest;
import com.luxury.hotel.dto.RegisterRequest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 请求参数校验工具：替代原先 DTO 上的 Bean Validation 注解，
 * 返回「字段名 -> 错误提示」的有序 Map（字段顺序即报错展示顺序），空 Map 表示校验通过。
 */
// 【文件导读】ValidationUtil 是请求参数校验工具，替代了 Spring 版本里写在 DTO 上的 Bean Validation 注解（如 @NotBlank、@Email），改成手写 if 判断。
// 谁在用：AuthServlet 处理注册 /api/auth/register、登录 /api/auth/login、刷新令牌 /api/auth/refresh 时先调这里；
// ViewServlet.registerSubmit 处理 /register 页面表单时也调 validate(RegisterRequest)，只取第一条错误翻译成中文后回显到 register.jsp。
// 返回值：Map<String,String>，键是出错字段名（如 email），值是英文提示；空 Map 表示全部通过。
// 用 LinkedHashMap 是为了保持字段检查顺序（firstName → lastName → email → password → phone），前端或页面按顺序展示时顺序稳定。
// 校验失败的后果：AuthServlet 调 writeValidationError 返回 HTTP 400，JSON 形如 {timestamp,status:400,error:Validation Failed,errors:{email:Invalid email format}}，前端据此在对应输入框旁提示。
public final class ValidationUtil {

    // 邮箱正则：Pattern.compile 把正则字符串预先编译成 Pattern 对象，static final 只编译一次，所有请求复用，比每次校验重新编译快。
    // 规则大意：开头 ^ 到结尾 $ 整串匹配；@ 前面允许字母、数字和 . _ % + -；@ 后面是字母数字和 . - 组成的域名；最后必须有一个点加至少两位字母的顶级域名。
    // 例子：alice@example.com 通过；alice@example（没有点）不通过；a@b.c（后缀只有 1 位）也不通过。它不是完整的 RFC 邮箱标准，只是够用的格式检查。
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    // 私有构造器 + final 类：这是工具类的常见写法，表示不需要也不能创建对象，所有方法都是 static，直接用类名调用。
    private ValidationUtil() {
    }

    // 校验注册请求（POST /api/auth/register 或 /register 表单）。
    // 参数 request 是 Jackson 或表单组装出的 RegisterRequest，含 firstName、lastName、email、password、phone（role 不在这里校验，AuthServlet 单独检查）。
    // 返回错误 Map：每个字段最多放一条错误，用 if / else if 保证；校验规则与数据库列长度对应：名字 50、邮箱 100、电话 20。
    // 密码要求 6~40 位是业务策略（数据库 password 列是 varchar(255)，存的是 BCrypt 哈希约 60 个字符，所以 40 不是列长度限制）。
    // 注意这些长度判断用的是原始字符串（没有 trim），只有邮箱格式检查用了 trim()；手机号允许不填，填了只限长度。
    public static Map<String, String> validate(RegisterRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        // 名字与姓氏：先判空（null 或全是空白都算空），再判长度不超过 50；数据库 users.first_name / last_name 是 varchar(50)，超长会在写库时报错，所以提前拦截。
        // 两个 if 是并列的，分别检查 firstName 和 lastName，互不影响。
        if (isBlank(request.getFirstName())) {
            errors.put("firstName", "First name is required");
        } else if (request.getFirstName().length() > 50) {
            errors.put("firstName", "First name cannot exceed 50 characters");
        }

        if (isBlank(request.getLastName())) {
            errors.put("lastName", "Last name is required");
        } else if (request.getLastName().length() > 50) {
            errors.put("lastName", "Last name cannot exceed 50 characters");
        }

        // 邮箱三步：必填 → 去掉首尾空格后匹配正则 → 原始长度不超过 100（users.email 是 varchar(100) 且有唯一索引）。
        // 顺序上先判格式再判长度：格式不对的邮箱直接提示 Invalid email format，不会再报长度问题。
        if (isBlank(request.getEmail())) {
            errors.put("email", "Email is required");
        } else if (!EMAIL_PATTERN.matcher(request.getEmail().trim()).matches()) {
            errors.put("email", "Invalid email format");
        } else if (request.getEmail().length() > 100) {
            errors.put("email", "Email cannot exceed 100 characters");
        }

        // 密码：必填且长度 6~40。页面上注册失败时，ViewServlet.translateValidation 会把这几句英文提示翻译成中文显示在表单顶部。
        if (isBlank(request.getPassword())) {
            errors.put("password", "Password is required");
        } else if (request.getPassword().length() < 6 || request.getPassword().length() > 40) {
            errors.put("password", "Password must be between 6 and 40 characters");
        }

        // 手机号选填：null 直接放行；填了才检查长度不超过 20（users.phone 是 varchar(20)）。
        // 实际限制：这里只限长度，不检查是不是数字或手机号格式，字母和符号也会通过。
        if (request.getPhone() != null && request.getPhone().length() > 20) {
            errors.put("phone", "Phone number cannot exceed 20 characters");
        }
        return errors;
    }

    // 校验登录请求（POST /api/auth/login 或 /login 表单）。
    // 和注册共用同一个方法名但参数类型不同，这叫方法重载，编译时按传入对象类型自动选对方法。
    // 邮箱同样要求必填且格式正确；密码只要求非空、不检查长度——登录只需确认用户填了密码，长度是否符合注册策略由注册时把关，
    // 真正的密码是否正确交给 AuthServlet 用 BCrypt 比对，这里只防止空值白跑一趟数据库。
    // 失败时 AuthServlet 返回 400 + errors JSON；ViewServlet 的登录页则自己检查必填，不调用这个方法。
    public static Map<String, String> validate(LoginRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        // 登录页邮箱校验：必填 + 格式正确；注意这里没有检查 100 字符上限，因为登录只需要能定位到账号，长度问题不会造成写入风险。
        if (isBlank(request.getEmail())) {
            errors.put("email", "Email is required");
        } else if (!EMAIL_PATTERN.matcher(request.getEmail().trim()).matches()) {
            errors.put("email", "Invalid email format");
        }
        // 登录密码只判非空，不限制 6~40 位：长度规则在注册时检查，登录这里只防空值，密码对错由后续 BCrypt 校验决定。
        if (isBlank(request.getPassword())) {
            errors.put("password", "Password is required");
        }
        return errors;
    }

    // 校验刷新令牌请求（POST /api/auth/refresh）：refreshToken 必须非空，否则 400。
    // 令牌内容是否有效、是否过期不在这里判断，由 AuthServlet 调 JwtUtil.validate 处理。
    public static Map<String, String> validate(RefreshRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (isBlank(request.getRefreshToken())) {
            errors.put("refreshToken", "Refresh token is required");
        }
        return errors;
    }

    // 判空小工具：value 为 null，或者去掉首尾空白后长度为 0（例如只输入了空格）都算空。
    // private 表示只在本类内部使用；static 表示不需要创建对象就能调用；返回 boolean（true 表示空）。
    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
