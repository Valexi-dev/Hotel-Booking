# 【文件导读】backend-jsp/Dockerfile 是 JSP 主站的容器镜像构建脚本，docker-compose.yml 里的 backend 服务用 build: ./backend-jsp 调用它，构建上下文就是 backend-jsp 目录。
# 它采用多阶段构建：第一阶段用带 Maven 和 JDK 21 的镜像把源码编译打包成 ROOT.war；第二阶段只把 ROOT.war 放进 Tomcat 10.1 镜像，构建工具和源码都不进最终镜像，体积更小、暴露面更少。
# 整体流程：复制 pom.xml 并预热 Maven 依赖（利用 Docker 层缓存）→ 复制 src 源码 → mvn clean package 得到 target/ROOT.war → 换到 Tomcat 镜像 → 删除自带示例应用 → 放入 ROOT.war → 暴露 8080 → 前台启动 Tomcat。
# 运行时配置不在镜像里：数据库地址、账号、密码、跨域来源由 docker-compose.yml 通过环境变量注入，由 AppConfig 读取；数据库为空时首次启动会自动执行 schema.sql 并导入 seed.sql。
# 如实说明两个部署注意点：① Dockerfile 不会重新构建 Tailwind 样式，页面用到的 assets/app.css 是仓库里预先生成并提交好的，改了 JSP 类名要按 README 在本地重新构建 app.css 再打包镜像；② 头像默认保存在容器内 Tomcat 工作目录下的 uploads，没有挂卷，重建容器会丢失，正式部署应设置 UPLOAD_DIR 到持久化目录。
# 每条指令的含义见下方逐行注释；改 Dockerfile 后需要重新执行 docker compose up -d --build 才会生效。
# ---- 构建阶段 ----
# 第一阶段开始：基础镜像 maven:3.9-eclipse-temurin-21 自带 Maven 3.9 和 Eclipse Temurin JDK 21，正好满足 pom.xml 要求的 Java 21；AS build 给这一阶段起名 build，供后面 COPY --from=build 引用。
# 为什么用多阶段：编译需要 Maven 和完整 JDK，但运行时只需要 Tomcat 和 WAR，把构建环境留在第一阶段就不会带进最终镜像。
FROM maven:3.9-eclipse-temurin-21 AS build
# 设置构建阶段的工作目录为 /app；后面的 COPY 和 RUN 都在这个目录下执行，pom.xml 被复制成 /app/pom.xml，打包产物在 /app/target/ROOT.war。
WORKDIR /app

# 先复制 pom 并预热依赖，利用 Docker 层缓存
# 先只复制 pom.xml：Docker 按指令逐层构建并缓存，只要 pom.xml 没变，下面下载依赖这一层就能直接复用缓存；改 Java 或 JSP 源码时不需要重新下载依赖，构建快很多。
# 注意这里的 pom.xml 是相对构建上下文 ./backend-jsp 的路径，不是相对仓库根目录。
COPY pom.xml .
# 预热依赖：mvn dependency:go-offline 让 Maven 把 pom 里声明的依赖和插件提前下载到镜像内的本地仓库；-B 是非交互批处理模式，-q 只输出错误，-DskipTests 跳过测试。
# 末尾的 || true 表示这一步失败也不中断构建：go-offline 偶尔会因为某些插件元数据下载失败而报错，真正缺的依赖会在后面的 package 阶段补齐；代价是如果网络彻底不通，要到下一步才会看到失败。
RUN mvn -B -q -DskipTests dependency:go-offline || true

# 再复制源码并打出 WAR
# 复制源码：把构建上下文里的 src 目录复制到 /app/src，包括 Java 源码、JSP 页面与静态资源、logback.xml、schema.sql、seed.sql、translations.json。
# .dockerignore 排除了 target、.idea 和 *.iml，避免把本机旧的构建产物带进镜像；这一步放在依赖预热之后，源码变化只会让这一层及其后的层重新执行。
COPY src ./src
# 正式打包：mvn -B -DskipTests clean package 先清掉旧 target，再编译 Java 21 字节码、处理页面资源、打出 target/ROOT.war（finalName 为 ROOT）。
# 这里没有加 -q，构建日志会显示在 docker build 输出里，出错时能看到具体是编译失败还是依赖下载失败。
RUN mvn -B -DskipTests clean package

# ---- 运行阶段 ----
# 第二阶段（运行镜像）：基于 tomcat:10.1-jdk21-temurin，Tomcat 10.1 实现 Jakarta Servlet 6.0 与 JSP 3.1，JDK 21 能运行 Java 21 字节码。
# 版本必须对应：代码里 import 的是 jakarta.servlet.*，如果用 Tomcat 9（javax.servlet.*）启动会报类找不到；反过来 pom 里 servlet-api 版本也要和 Tomcat 10.1 对齐。
# 这个阶段不继承第一阶段，构建工具 Maven 和源码都不会出现在最终镜像里。
FROM tomcat:10.1-jdk21-temurin
# 删除 Tomcat 镜像自带的 webapps 内容（默认的 ROOT、docs、examples、manager、host-manager 等），只留下空目录。
# 原因有两个：① 避免默认首页抢占根路径 /，让我们的 ROOT.war 部署后直接成为根应用；② 去掉管理后台和示例应用，减少不必要的攻击面。
RUN rm -rf /usr/local/tomcat/webapps/*
# 从构建阶段复制产物：--from=build 指向上面的 AS build 阶段，把 /app/target/ROOT.war 复制到 Tomcat 的 webapps 目录并命名为 ROOT.war。
# Tomcat 启动时会自动把 ROOT.war 解压成 webapps/ROOT 并部署在根上下文 /，所以页面地址是 http://主机:端口/home、接口是 /api/...；如果这里文件名不是 ROOT.war，上下文路径就会变成 /ROOT 或其它名字，页面里的绝对链接和 Cookie 路径都会对不上。
COPY --from=build /app/target/ROOT.war /usr/local/tomcat/webapps/ROOT.war

# 声明容器内 Tomcat 监听的端口是 8080；EXPOSE 只是元数据，真正把端口映射到宿主机的是 docker-compose.yml 里的 ports（默认把宿主机 80 映射到容器 8080，可用 APP_PORT 修改）。
EXPOSE 8080
# 容器启动命令：exec 形式执行 catalina.sh run，run 让 Tomcat 在前台运行，容器主进程不会退出，日志直接打到标准输出，docker compose logs -f backend 能看到启动和访问日志。
# 如果改成 startup.sh（后台启动）或 catalina.sh start，主进程会立刻结束，容器会马上退出；使用 exec 形式还能让 docker stop 的 SIGTERM 信号直接传给 Tomcat 进程，便于优雅停机。
CMD ["catalina.sh", "run"]
