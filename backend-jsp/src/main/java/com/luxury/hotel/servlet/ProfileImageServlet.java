package com.luxury.hotel.servlet;

import com.luxury.hotel.config.AppConfig;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;

/**
 * /api/users/profile-image/* 接口：处理头像图片的上传与读取。
 * 上传时用 UUID 重命名文件并按 UPLOAD_DIR 落盘；读取时校验路径归一化结果仍在
 * 上传目录内，防止通过 ../ 做目录穿越。
 */
// 【文件导读】ProfileImageServlet 负责用户头像文件的「上传」和「读取」两件事，web.xml 把它映射到 /api/users/profile-image/*，并且只给这个 Servlet 配了 <multipart-config>（max-file-size 和 max-request-size 都是 5242880 字节即 5MB，file-size-threshold 是 1048576 字节即 1MB）。
// 为什么映射能精确落到本类：UsersServlet 的映射是 /api/users/*，本类是更长的 /api/users/profile-image/*；Servlet 规范规定路径前缀映射取最长匹配，所以头像请求走这里，/api/users 下的其他请求仍走 UsersServlet。
// 两条路由：① POST /api/users/profile-image：上传头像，要求已登录，请求必须是 multipart/form-data，表单字段名固定为 file；成功返回 200 和 JSON {"url":"http://主机:端口/上下文路径/api/users/profile-image/随机文件名.扩展名"}；失败返回 401 或 400（空响应体），磁盘写入失败最终 500。② GET /api/users/profile-image/{文件名}：把磁盘上的图片二进制流写回浏览器（不是 JSON），供 <img src> 直接显示；文件不存在或路径不合法回 404 空响应。
// 页面里谁在调：个人中心 /dashboard 的「编辑资料」标签页，customer-dashboard.jsp 里的文件选择框 #avatar-upload（accept="image/*"）监听 change 事件，把选中的文件放进 FormData 的 file 字段，调 LUX.api('POST', '/users/profile-image', formData)；成功拿到 result.url 后写进隐藏输入框 #profile-image 并弹「头像已上传」toast。用户再点保存时，页面发 PUT /api/users/profile 把 profileImage 字符串存进 users.profile_image 列。之后任何页面渲染 <img src="${viewUser.profileImage}"> 时，浏览器会发 GET /api/users/profile-image/{文件名} 来取图。
// LUX.api 对 FormData 的特殊处理：它检测到 payload 是 FormData 时不设置 Content-Type，让浏览器自动生成带 boundary 的 multipart/form-data 请求头，同时仍会在请求头里带 Authorization: Bearer 访问令牌；收到 401 时会尝试用 refreshToken 换新令牌后重试一次。
// 权限与调用链：上传 POST → CorsFilter → JwtAuthFilter 解析令牌、查库得到 AuthUser 放进 request 属性（POST 不在公开白名单，未登录直接 401）→ AuthorizationRules 放行任何已登录角色 → Tomcat 按 web.xml 分发 → doPost 写文件 → writeJson 返回 URL。读取 GET → JwtAuthFilter 仍会经过（带令牌就解析），但 AuthorizationRules 把 GET /api/users/profile-image/ 开头列为公开路径，所以 <img> 不带令牌也能取到图。
// 文件存哪里：AppConfig.uploadDir() 决定目录（默认相对路径 uploads，可用 JVM 参数或环境变量 UPLOAD_DIR 覆盖），本类把它转成绝对路径并 normalize；数据库 users.profile_image 只存 URL 字符串，不存图片二进制；本类不访问数据库。
// 安全措施与如实说明的限制：已经做的是「UUID 重命名文件、扩展名只保留点号加 1~10 位字母数字、读取时用 resolve+normalize+startsWith+isRegularFile 防目录穿越、web.xml 限制上传 5MB」。还没做的是「图片类型白名单、文件头魔数校验、图片二次编码、旧头像文件清理」：扩展名只做了字符格式检查，没有限制必须是 jpg/png；probeContentType 是按文件名扩展名猜 MIME 的，可能返回 null（兜底 image/jpeg）或非图片类型。因此已登录用户理论上能上传 .html/.svg 等文件并通过 GET 原样取回，生产环境应补白名单与 Content-Disposition/nosniff 等防护。答辩时如实说明，不要夸大安全性。
// 读代码顺序：先看 doGet 的路径校验与流式输出，再看 doPost 的「鉴权 → 校验 Content-Type → getPart → 校验大小 → 生成文件名 → 落盘 → 拼 URL 返回」，最后看 uploadDir 如何读取配置。
public class ProfileImageServlet extends BaseApiServlet {

    // GET /api/users/profile-image/{文件名}：读取并输出头像图片。
    // 为什么不用 writeJson：响应体是图片二进制而不是 JSON，所以要自己设置 Content-Type、Content-Length，再把文件字节流复制到 response.getOutputStream()。
    // 为什么方法签名只 throws IOException 没有 ServletException：这里不调用会抛 ServletException 的 API，读文件只涉及 java.io 异常，和父类 doGet 声明的更宽异常范围兼容。
    // 状态码：成功 200 加图片字节；path 为空、文件不存在、路径试图跳出上传目录都回 404 且不写响应体（浏览器 <img> 会显示裂图）。读取中途磁盘出错抛 IOException，可能被基类记为 500。
    // 为什么 GET 不要求登录：页面里的 <img src> 不会自动带 Authorization 请求头，若要求令牌头像就加载不出来；AuthorizationRules 因此把 GET 头像路径列为公开。代价是拿到完整 URL 的任何人（包括未登录）都能查看这张图，URL 里的文件名是随机 UUID，不容易被枚举。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getPathInfo();
        // request.getPathInfo() 是 URL 去掉 /api/users/profile-image 后剩下的部分：GET /api/users/profile-image/abc.png 时是 "/abc.png"；请求 /api/users/profile-image 时是 null，请求 /api/users/profile-image/ 时是 "/"（长度为 1）。
        // path 为 null 或长度不超过 1 说明没给文件名，直接回 404。
        if (path == null || path.length() <= 1) {
            // SC_NOT_FOUND 就是 404；这里不用 writeError 写 JSON，是因为请求方通常是 <img>，只需要一个失败状态，不必返回 JSON。
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        // 去掉开头的斜杠得到文件名，例如 "/3f2a9c1b-7d4e-4a5f-9c3b-1a2b3c4d5e6f.png" → "3f2a...png"。
        // 注意：Tomcat 会先把 URL 里的百分号编码解码，所以这里可能收到 ".."、"../" 等字符，必须在下面做归一化校验。
        String filename = path.substring(1);
        // uploadDir() 返回上传目录的绝对、归一化 Path（例如 D:/tomcat/uploads），它是判断路径是否越界的基准。
        Path baseDir = uploadDir();
        // resolve 把文件名拼到上传目录后面：baseDir.resolve("abc.png") → 上传目录/abc.png；如果 filename 是绝对路径，resolve 会直接用它。
        // normalize 会消掉路径里的 "." 和 ".."：假设 filename 是 "../WEB-INF/web.xml"，resolve 得到 上传目录/../WEB-INF/web.xml，normalize 后变成 上传目录的上一级/WEB-INF/web.xml。这一步是为了让后面的前缀比较能识别出越界。
        Path file = baseDir.resolve(filename).normalize();
        // 两道校验：① !file.startsWith(baseDir) 判断归一化后的路径是否还在上传目录之内——目录穿越的例子：filename = "../secret.txt" 归一化后跑到上传目录外面，startsWith 为 false，直接拒绝；② !Files.isRegularFile(file) 判断目标是否存在且是普通文件，目录、符号链接指向的特殊情况、不存在的文件都会被拒绝。
        // 为什么越界也回 404 而不是 403：不向探测者暴露「这个文件存在但你不能看」，统一当成资源不存在更安全。
        // 老师可能追问：只做 replace("..", "") 行不行？答：字符串替换容易漏掉编码变体或绝对路径；先 resolve 再 normalize 再 startsWith 是更可靠的白名单式判断。
        if (!file.startsWith(baseDir) || !Files.isRegularFile(file)) {
            // 文件不存在或路径越界时回 404，不输出任何内容。
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        // Files.probeContentType 按文件名（主要是扩展名）猜 MIME 类型，例如 .png → image/png、.jpg → image/jpeg；不同操作系统和 JDK 的探测结果可能不同，猜不出时返回 null。
        String contentType = Files.probeContentType(file);
        // 三元运算符：探测到类型就用探测值，否则兜底 image/jpeg，让浏览器至少按图片处理。
        // 如实说明：这里没有校验文件内容真的是图片，也没有强制 nosniff，类型完全依赖扩展名猜测。
        response.setContentType(contentType != null ? contentType : "image/jpeg");
        // 设置 Content-Length 为文件字节数，浏览器可以显示下载进度并在连接提前结束时知道数据不完整；用 Long 版本支持大于 2GB 的文件（虽然上传限制只有 5MB）。
        response.setContentLengthLong(Files.size(file));
        // try-with-resources：圆括号里打开的 InputStream 在代码块结束时自动 close()，即使复制中途抛异常也会关闭文件句柄，避免文件被占用或句柄泄漏。
        try (InputStream input = Files.newInputStream(file)) {
            // transferTo 把输入流里的字节分块复制到响应的输出流，直到读完；不把整张图先读进内存，节省内存也适合大文件。
            input.transferTo(response.getOutputStream());
        }
    }

    // POST /api/users/profile-image：接收 multipart/form-data 上传的头像文件，保存到上传目录并返回可访问的 URL。
    // 请求要求：必须已登录；Content-Type 必须是 multipart/form-data（浏览器 FormData 会自动设置并带 boundary）；表单字段名必须是 file；文件大小不能超过 web.xml 给本 Servlet 配置的 5MB；文件内容不能为空。
    // 成功响应：HTTP 200，JSON {"url":"http://localhost:8080/上下文路径/api/users/profile-image/随机UUID.扩展名"}，例如 {"url":"http://localhost:8080/luxury-hotel/api/users/profile-image/9b1c...e4.png"}；页面脚本把这个 URL 写进隐藏输入框，等用户点保存再由 PUT /api/users/profile 写入数据库。
    // 失败响应：未登录 401 {"message":"Unauthorized"}；Content-Type 不对、getPart 解析失败或超过 5MB、file 字段缺失或文件大小为 0 都回 400（空响应体，页面 LUX.api 抛 HTTP 400，catch 后弹上传失败提示）；磁盘目录不可写等 IOException 会从方法抛出，由基类处理成 500。
    // 为什么上传要登录而下载不用：上传会往服务器磁盘写文件，必须确认身份、便于追责；下载只是给 <img> 展示，公开可读体验更好。
    // 限制汇总：没有做图片扩展名白名单和文件头魔数校验；旧头像被替换后旧文件不会自动删除；所有文件平铺在同一个上传目录里，没有按用户分目录。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 取 JwtAuthFilter 解析 Bearer 令牌后放进 request 属性的登录用户。POST 不在 AuthorizationRules 的公开白名单里，未登录请求在过滤器就会被 401 拦下；这里再判一次是 Servlet 自己的兜底。
        AuthUser authUser = authUser(request);
        // 没有有效登录身份就回 401 {"message":"Unauthorized"}，不读取也不保存任何文件。注意这里只校验「已登录」，没有限制角色，ADMIN/CUSTOMER/STAFF 都可以上传头像。
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        // getContentType 返回请求头 Content-Type 的原始字符串，例如 multipart/form-data; boundary=----WebKitFormBoundary...。
        String contentType = request.getContentType();
        // 为什么先检查 Content-Type：只有 multipart/form-data 请求才能用 request.getPart 解析文件；如果是 application/json 或普通表单，直接调 getPart 会抛异常。
        // toLowerCase().startsWith(...) 忽略大小写和后面的 boundary 参数，只要求媒体类型是 multipart/form-data。
        if (contentType == null || !contentType.toLowerCase().startsWith("multipart/form-data")) {
            // 不是 multipart 请求回 400 空响应。前端 customer-dashboard.jsp 的 catch 会拿到 'HTTP 400' 并弹「上传失败」提示。
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        Part filePart;
        // Part 是 Servlet 3.0 用来表示 multipart 请求中某一个表单字段的接口；getPart("file") 按字段名取出页面上 formData.append('file', file) 对应的那一段，里面带文件名、大小、Content-Type 和输入流。
        // 本 Servlet 能在 web.xml 里配置 multipart-config 就是因为这段配置：没有配置时 getPart 会抛异常。
        try {
            filePart = request.getPart("file");
        // 这里用多异常捕获：ServletException 表示请求不是合法 multipart 或解析出错；IllegalStateException 典型是文件超过 web.xml 配置的 max-file-size / max-request-size（5MB），或者请求本身不是 multipart。
        // 捕获后不把堆栈给前端，只记一条 warn 日志并回 400；文件不会被写入磁盘。
        } catch (ServletException | IllegalStateException e) {
            // log 是父类 BaseApiServlet 里 protected static final 的 SLF4J Logger，子类直接继承使用；{} 是占位符，会把异常信息填进去写到服务器日志，方便排查是超大小还是格式错误。
            log.warn("Invalid profile image upload: {}", e.getMessage());
            // 解析失败或超大小统一回 400。
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        // 两种没选到有效文件的情况：表单里没有 file 字段（getPart 返回 null），或者选了一个 0 字节的空文件（getSize() 返回字节数 0）；都回 400，不创建文件。
        if (filePart == null || filePart.getSize() == 0) {
            // 空文件也回 400，避免在上传目录留下 0 字节垃圾文件。
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        // extension 保存文件扩展名（含点号，如 ".png"），默认空串表示不保留扩展名。
        String extension = "";
        // getSubmittedFileName 返回浏览器提交的原始文件名（如 "我的照片.PNG" 或某些客户端带的完整路径），可能为 null；它只用来取扩展名，绝不会直接拿来当磁盘文件名。
        String submittedName = filePart.getSubmittedFileName();
        // 有文件名且包含点号时才取扩展名：lastIndexOf('.') 找最后一个点，避免 "a.b.png" 取错位置。
        if (submittedName != null && submittedName.lastIndexOf('.') >= 0) {
            // 从最后一个点截到末尾，例如 "photo.PNG" → ".PNG"。
            extension = submittedName.substring(submittedName.lastIndexOf('.'));
            // 用正则校验扩展名格式：必须以点号开头，后面只能跟 1 到 10 位字母或数字（Java 字符串里 \\. 表示正则的转义点号，匹配真正的 '.'）。
            // 不合法就把 extension 置为空串，例如扩展名里带空格、斜杠、中文或长度超过 10 都会被丢弃。
            // 如实说明：这条正则只限制「扩展名的字符形状」，没有限制「必须是图片扩展名」；比如 .html、.svg、.js 也能通过。前端 input 的 accept="image/*" 只是浏览器的选择提示，可以被绕过。
            if (!extension.matches("\\.[A-Za-z0-9]{1,10}")) {
                extension = "";
            }
        }
        // UUID.randomUUID() 生成一个几乎不可能重复的随机标识（形如 9b1c2d3e-4f5a-6b7c-8d9e-0f1a2b3c4d5e），拼上扩展名作为磁盘文件名。
        // 为什么不用原始文件名：避免同名文件互相覆盖、避免文件名里带路径或特殊字符引发安全问题，也让别人无法靠猜文件名枚举头像。
        String filename = UUID.randomUUID() + extension;
        // 拿到上传目录的绝对归一化路径；目录可能还不存在（第一次部署或刚清空过），下一步负责创建。
        Path directory = uploadDir();
        // 创建目录及其不存在的父目录；目录已存在时不会报错，所以每次上传都调是安全的。如果进程没有写权限会抛 IOException，最终变成 500。
        Files.createDirectories(directory);
        // filePart.getInputStream() 拿到上传文件的字节流；try-with-resources 保证复制完或出错时自动关闭。
        try (InputStream input = filePart.getInputStream()) {
            // 把上传内容复制到「上传目录/随机文件名」；REPLACE_EXISTING 表示目标已存在就覆盖（UUID 冲突概率极低，写上只是稳妥）。
            // 注意：这里没有做图片解码或重新编码，上传什么字节就存什么字节，这也是为什么需要在前面的类型校验上加强（当前实现只做了扩展名格式检查）。
            Files.copy(input, directory.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        }

        // 拼出可访问的完整 URL：协议（http/https）+ 服务器主机名 + 端口 + 上下文路径 + 固定路径 /api/users/profile-image/ + 文件名。
        // 例：本机 Tomcat 8080、上下文路径 /luxury-hotel 时得到 http://localhost:8080/luxury-hotel/api/users/profile-image/9b1c...e4.png；这个 URL 交给页面后，<img src> 会再发 GET 请求由本类 doGet 读文件。
        // 如实说明：scheme、主机名、端口取自本次请求，如果部署在反向代理后面可能拿到的是内网地址；而且这里总是带端口号。
        String url = request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort()
                // request.getContextPath() 是应用部署的上下文路径（ROOT 部署时为空串），和 servlet 映射路径 /api/users/profile-image/ 拼在一起，正好对应本类 doGet 的读取地址。
                + request.getContextPath() + "/api/users/profile-image/" + filename;
        // 返回 200 和 JSON {"url":"..."}；Map.of 创建不可变单键映射，键 url 与 customer-dashboard.jsp 里 result.url 对应。页面把 URL 填进隐藏输入框并提示「头像已上传」，但此时还没写数据库，用户点保存才通过 PUT /api/users/profile 写入 users.profile_image。
        writeJson(response, HttpServletResponse.SC_OK, Map.of("url", url));
    }

    // 私有工具方法：读取头像上传目录并转成绝对、归一化路径。
    // 为什么每次调用都重新读配置：AppConfig.uploadDir() 本身就是「用到时才读」——先看 JVM 系统属性 UPLOAD_DIR，再看环境变量，最后默认 "uploads"；这样部署时改配置不用改代码。
    // 为什么必须 toAbsolutePath().normalize()：相对路径 "uploads" 是相对 Tomcat 进程的工作目录，不是 webapp 目录；转成绝对路径后，doGet 里 file.startsWith(baseDir) 的字符串前缀比较才可靠；normalize 去掉路径中的 "." 和 ".."，避免配置里带冗余段导致误判。
    private Path uploadDir() {
        // Paths.get 把配置字符串转成 Path 对象（NIO 的文件路径抽象），toAbsolutePath 基于当前工作目录补全，normalize 规整路径写法。
        // 部署建议：默认的 "uploads" 会落在 Tomcat 启动目录下，位置不直观；正式部署最好用环境变量 UPLOAD_DIR 指定一个明确可写、不在 webapp 目录内的位置。
        return Paths.get(AppConfig.uploadDir()).toAbsolutePath().normalize();
    }
}
