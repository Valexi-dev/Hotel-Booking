# 澜庭酒店 LANTING HOTEL — 酒店预订管理系统

一套面向企业级场景的精品酒店预订管理系统。默认界面为 **JSP 服务端渲染**（Jakarta Servlet、JSP、JavaBean、EL/JSTL、原生 JS/CSS），由 **Tomcat 10.1** 直接提供页面；数据层使用 **JDBC + HikariCP + MariaDB**。REST API 与业务服务保持不变，`frontend/` 中的 React 版本仅作为验收对照。

品牌视觉沿用原设计系统：深祖母绿 `#263D35`、暖陶土 `#806645`、香槟金 `#B49A72`，Playfair Display 衬线标题、玻璃拟态、响应式布局与中英双语。

---

## 🌟 技术栈

### JSP 界面（默认运行入口）
- **视图：** JSP + JSP Include（导航/页脚/图标精灵）+ EL + JSTL + JavaBean
- **控制：** `ViewServlet` 统一处理 `/home`、`/hotels/*`（酒店详情，静态图片自动交由 Tomcat 默认 Servlet）、`/book`、`/login`、`/register`、`/dashboard`、`/staff`、`/admin` 等页面路由
- **交互：** 原生 JavaScript（预订向导、标签页、通知轮询、弹窗表单、上传、支付模拟）
- **样式：** Tailwind CSS 构建产物 `assets/app.css` + `assets/icons.svg`（Lucide 图标内联精灵）
- **图表：** 服务端计算 Recharts 兼容刻度，原生 SVG 折线图（单调曲线、悬停提示）与 SVG 入住率环图（5° 切口、悬停提示）
- **国际化：** `Messages` JavaBean 读取与 React 同源的词典，支持 `?lang=zh|en` 与会话/Cookie 持久化
- **运行容器：** Apache Tomcat 10.1（WAR 部署，`finalName=ROOT`，端口 `8081`）
- **数据访问：** 原生 JDBC + HikariCP 连接池、MariaDB/MySQL 8.0+
- **安全：** 服务端 Session 页面守卫 + JWT 过滤器保护 API；BCrypt 密码哈希

### React 对照版本（非默认）
- React 18 + Vite + Tailwind CSS + Recharts + Axios
- 保留在 `frontend/`，用于逐页视觉与交互验收对照，不参与 JSP 页面运行时
- 默认端口 `5173`，需要时通过 `.\start.ps1 -WithFrontend` 启动

---

## 📂 项目目录结构

```
Hotel-Booking/
├── backend-jsp/                   # JSP 主站 + REST API（WAR）
│   ├── tailwind.config.cjs        # JSP 站点的 Tailwind 构建配置
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/luxury/hotel/
│       │   ├── config/            # 数据源、建表与种子初始化
│       │   ├── dao/               # JDBC 数据访问
│       │   ├── dto/               # 请求/响应 JavaBean
│       │   ├── filter/            # CORS 与 JWT 鉴权过滤器
│       │   ├── security/          # JWT 工具、登录用户、API 路由规则
│       │   ├── service/           # 业务逻辑（JDBC 事务）
│       │   ├── servlet/           # 全部 REST Servlet
│       │   └── view/              # ViewServlet、ViewUser、Messages（JSP 视图层）
│       ├── resources/             # schema.sql、seed.sql、translations.json、logback.xml
│       └── webapp/
│           ├── assets/            # app.css、app.js、js/（看板与预订向导）、icons.svg、hero 图片
│           ├── brand/ hotels/ rooms/   # 原始品牌/酒店/房型静态资源
│           ├── WEB-INF/views/     # 首页、详情、预订、登录注册、三种控制台及共用 include
│           ├── WEB-INF/web.xml
│           └── index.jsp          # 转发到 /home
├── frontend/                      # React 验收对照版本（默认不启动）
├── backend/                       # 旧 Spring Boot 后端（契约对照/回滚）
├── database/                      # 数据库初始化脚本 luxury_resort_db.sql（建表 + 初始数据）
├── tools/                         # 项目内便携工具（Maven、Tomcat、MariaDB，已忽略提交）
├── docker-compose.yml             # Docker 部署（默认 JSP 直出）
├── start.ps1 / stop.ps1           # 一键启动/关闭
├── AGENTS.md                      # 项目协作约束
└── README.md
```

---

## 🔑 默认测试账号

| 角色       | 用户名（邮箱）               | 密码            | 登录后首页        |
| -------- | --------------------- | ------------- | ------------ |
| **管理员**  | `admin@luxury.com`    | `admin123`    | `/admin`     |
| **酒店员工** | `staff@luxury.com`    | `staff123`    | `/staff`     |
| **客户**   | `customer@luxury.com` | `customer123` | `/dashboard` |

---

## 🚀 安装与启动

### 环境要求
- Java 21
- 项目内已包含便携版 Maven（`tools/apache-maven-3.9.9`）、Tomcat（`tools/tomcat/apache-tomcat-10.1.34`）与 MariaDB（`tools/mariadb-11.4.2-winx64`）
- 仅当需要启动 React 对照站点时才需要 Node.js/npm

### 方式一：一键启动（推荐）
```powershell
.\start.ps1
```
脚本依次启动数据库与 JSP 站点，浏览器访问 **http://localhost:8081/** 即可。

如需同时启动 React 对照版本：
```powershell
.\start.ps1 -WithFrontend
# JSP 主站 http://localhost:8081
# React 对照 http://localhost:5173
```

关闭：`.\stop.ps1`。运行日志位于 `.tmp\logs`。

### 方式二：手动启动
```powershell
# 1) 启动 MariaDB
.\tools\mariadb-11.4.2-winx64\bin\mariadbd.exe --defaults-file=".\tools\mariadb-data\my.ini" --console

# 2) 构建并部署 JSP 站点（先确认 java -version 为 21）
$env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent (Get-Command java).Source)
$mvnArgs = @('-f', 'backend-jsp\pom.xml', 'clean', 'package', '-DskipTests',
  "-Dmaven.repo.local=$PWD\.m2")
if (Test-Path 'tools\maven-settings.xml') { $mvnArgs = @('-s', 'tools\maven-settings.xml') + $mvnArgs }
$env:MAVEN_USER_HOME = "$PWD\.maven"
.\tools\apache-maven-3.9.9\bin\mvn.cmd @mvnArgs
Remove-Item -Recurse -Force .\tools\tomcat\apache-tomcat-10.1.34\webapps\ROOT -ErrorAction SilentlyContinue
Copy-Item .\backend-jsp\target\ROOT.war .\tools\tomcat\apache-tomcat-10.1.34\webapps\ROOT.war -Force
$env:CATALINA_HOME="$PWD\tools\tomcat\apache-tomcat-10.1.34"
$env:CATALINA_BASE=$env:CATALINA_HOME
.\tools\tomcat\apache-tomcat-10.1.34\bin\catalina.bat run
```

访问 `http://localhost:8081/`。数据库为 `luxury_resort_db`，首次启动自动执行 `schema.sql` 并在空库导入 `seed.sql`；连接可通过 `DB_URL`、`DB_USER`、`DB_PASSWORD` 覆盖。

### 数据库初始化（手动导入）
`database/luxury_resort_db.sql` 为完整的建表与初始数据脚本（MySQL 8.0+ / MariaDB 10.5+ 通用，可重复执行），包含全部 13 张表以及演示账号、酒店、房型、订单等初始数据：

```powershell
mysql -u root -p --default-character-set=utf8mb4 < database\luxury_resort_db.sql
```

脚本会自动创建数据库 `luxury_resort_db`（字符集 `utf8mb4`）并切换到该库，导入后即可直接启动应用。

### JSP 页面路由

| 路径 | 页面 | 访问要求 |
|---|---|---|
| `/`、`/home` | 首页（Hero、搜索、酒店列表、品牌价值） | 公开 |
| `/hotels/{id}` | 酒店详情（房型、概览、设施、评价、收藏、可订查询） | 公开 |
| `/book?roomId=...` | 6 步预订向导（核验、住客、优惠、支付、扫码/银行卡、发票） | 客户/管理员 |
| `/login`、`/register` | 登录、注册 | 公开 |
| `/dashboard` | 顾客控制台（订单、取消、支付、评价、资料/头像上传） | 客户 |
| `/staff` | 员工控制台（入住/退房、搜索、刷新） | 员工/管理员 |
| `/admin` | 管理员控制台（KPI、营收折线、入住率环图、酒店/房型/员工/优惠 CRUD） | 管理员 |
| `/about`、`/contact` | 关于、联系 | 公开 |
| `/api/*` | 原有 REST API（JWT） | 见各接口 |

未登录访问受保护页面会跳转 `/login?next=...`，角色不符会回到首页或对应控制台；登录后页面通过服务端 Session 渲染，同时把 JWT 写入浏览器存储供页面交互调用原有 API。

### 重新构建 JSP 样式
JSP 页面与原生 JS 共享 Tailwind 工具类。修改模板后可执行：
```powershell
D:\nodejs\node.exe frontend\node_modules\tailwindcss\lib\cli.js `
  -c backend-jsp\tailwind.config.cjs `
  -i backend-jsp\src\main\webapp\assets\tailwind-input.css `
  -o backend-jsp\src\main\webapp\assets\app.css --minify
```

---

## 🐳 Docker 部署（云服务器）

默认由 Tomcat 容器直接提供 JSP 页面，不再依赖 Nginx/React 构建；数据库默认使用**宿主机 MySQL**。

```
浏览器 ──▶ backend (JSP/Tomcat :8080) ──JDBC──▶ 宿主机 MySQL 8.x :3306
```

```bash
export APP_PORT=80
export DB_PASSWORD='请替换为强密码'

docker compose up -d --build
docker compose ps
docker compose logs -f backend
```

访问 `http://服务器IP/`。React 对照站点需要显式启用：
```bash
docker compose --profile react up -d --build
# http://服务器IP:5173
```

| 变量 | 默认值 | 说明 |
|---|---|---|
| `APP_PORT` | `80` | JSP 主站对外端口（映射容器 8080） |
| `DB_HOST` | `host.docker.internal` | 宿主机地址（Linux 由 `extra_hosts` 的 `host-gateway` 提供） |
| `DB_PORT` | `3306` | 宿主机 MySQL 端口 |
| `DB_NAME` | `luxury_resort_db` | 数据库名称 |
| `DB_USER` | `hotel` | 应用数据库账号 |
| `DB_PASSWORD` | `Khaviya@2003` | 应用数据库密码，**上线前务必修改** |
| `APP_CORS_ALLOWED_ORIGINS` | `*` | 后端允许的跨域来源，同源访问时一般无需修改 |

宿主机 MySQL 初始化（仅首次）：

```sql
CREATE DATABASE IF NOT EXISTS luxury_resort_db
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'hotel'@'%' IDENTIFIED BY '你的密码';
GRANT ALL PRIVILEGES ON luxury_resort_db.* TO 'hotel'@'%';
FLUSH PRIVILEGES;
```

首次启动时若库为空，后端会自动执行 `schema.sql` 并导入 `seed.sql`；已有数据则跳过。

若宿主机没有 MySQL，可启用内置 MariaDB 备选（需同时设置 `DB_HOST=db`）：

```bash
docker compose --profile docker-db up -d
```

内置库数据保存在命名卷 `db_data` 中，重建容器不会丢失。

---

## 🔍 新旧后端契约测试

仓库保留旧 Spring Boot 后端（`backend/`）用于对照与回滚。启动旧后端（8080）后运行：
```powershell
.\contract-test.ps1
```
脚本会以客户/管理员身份登录，逐字节比对 22 个只读接口的状态码与响应体（自动归一化主机地址与集合顺序），任一差异都会返回非零退出码。
