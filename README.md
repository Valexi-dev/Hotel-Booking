# 澜庭酒店 LANTING HOTEL — 酒店预订管理系统

一套面向企业级场景的精品酒店预订管理系统，基于 **JSP + JavaBean + Servlet + JDBC（Java 21 / Tomcat 10.1）**、**React（Vite + Tailwind CSS）** 与 **MariaDB/MySQL** 构建。

系统采用高端奢华品牌视觉风格（深祖母绿 `#0F6E5C` / 暖陶土 `#C2703D`、Playfair 衬线字体、玻璃拟态与 Framer Motion 过渡动画），适用于高端酒店品牌。

---

## 🌟 技术栈与基础设施

### 后端
- **核心框架：** Jakarta Servlet 6.0、JSP、JavaBean、Java 21
- **运行容器：** Apache Tomcat 10.1（WAR 部署，`finalName=ROOT`）
- **数据访问：** 原生 JDBC + HikariCP 连接池、MariaDB/MySQL 8.0+
- **安全：** 自定义 JWT 过滤器（无状态令牌、刷新令牌）与 BCrypt 密码哈希
- **工具库：** Jackson（JSON）、Logback（日志）、jjwt
- **默认端口：** `8081`（本地 Tomcat），Docker 容器内为 `8080`

### 前端
- **框架：** React.js 18（Vite 单页应用）
- **样式：** Tailwind CSS（定制品牌主题与玻璃拟态模糊层）
- **动画：** Framer Motion（布局过渡动画与交互式弹窗）
- **图表：** Recharts（KPI 图表、月度营收曲线、入住率）
- **网络请求：** Axios 客户端（拦截器自动注入并刷新 JWT 请求头）
- **默认端口：** `5173`

### 国际化
- 右上角地球图标支持中英文一键切换，语言选择持久化到浏览器 `localStorage`
- 界面文案、后端返回的酒店/房型/设施/订单状态等动态内容均支持中文显示

### 图片资源优化
- 本地酒店/房型图片统一转为多尺寸 WebP（酒店主图 800/1280/1600，房型图 480/960）
- 通过 `frontend/src/utils/imageOptimized.js` 和 `imageVariants.js` 自动生成 `srcSet`，浏览器按屏幕选择合适尺寸
- 首页 hero 使用 1280/1920 两档 WebP，并通过 `fetchpriority="high"` 优先加载
- 列表图片启用懒加载与异步解码；外部 Unsplash 图片统一追加 `auto=format` 参数
- 当前构建产物约 2.5 MB、图片资源约 1.6 MB（优化前分别约 4.0 MB、2.5 MB）

---

## 📂 项目目录结构

```
Hotel-Booking/
├── backend-jsp/             # 当前 JSP + Servlet + JDBC 后端（WAR）
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/luxury/hotel/
│       │   ├── bean/            # JSP 页面使用的 JavaBean
│       │   ├── config/          # 数据源、应用配置、建表与种子初始化
│       │   ├── dao/             # JDBC 数据访问
│       │   ├── dto/             # 请求与响应 JavaBean
│       │   ├── exception/       # 统一 API 异常
│       │   ├── filter/          # CORS 与 JWT 鉴权过滤器
│       │   ├── security/        # JWT 工具、登录用户、路由规则
│       │   ├── service/         # 业务逻辑（JDBC 事务）
│       │   └── servlet/         # 全部 REST Servlet
│       ├── resources/           # schema.sql、seed.sql、logback.xml
│       └── webapp/              # web.xml 与 JSP 状态/错误页
├── backend/                 # 旧 Spring Boot 后端（保留用于契约对照/回滚）
├── frontend/
│   ├── Dockerfile
│   ├── nginx.conf
│   ├── package.json
│   ├── tailwind.config.js
│   ├── src/
│   │   ├── components/      # 导航栏、页脚、受保护路由守卫
│   │   ├── context/         # AuthContext、LanguageContext、NotificationContext
│   │   ├── i18n/            # 中英文词典与动态数据翻译
│   │   ├── pages/           # 首页、详情、预订向导、各类控制台
│   │   ├── services/        # Axios API 客户端
│   │   ├── App.jsx
│   │   ├── index.css
│   │   └── main.jsx
│   └── index.html
├── tools/                   # 项目内便携工具（Maven、Tomcat、MariaDB，已忽略提交）
├── docker-compose.yml       # Docker 一键部署编排
├── contract-test.ps1/.cmd   # 新旧后端契约对照测试
├── start.cmd / start.ps1    # 一键启动脚本
├── stop.cmd / stop.ps1      # 一键关闭脚本
├── AGENTS.md                # 项目协作约束
└── README.md
```

---

## 🔑 默认测试账号

应用启动时会自动初始化三种角色的账号，方便直接体验各控制台：

| 角色 | 用户名（邮箱） | 密码 | 资料描述 |
|---|---|---|---|
| **管理员** | `admin@luxury.com` | `admin123` | Victoria Sterling（控制台管理员） |
| **酒店员工** | `staff@luxury.com` | `staff123` | Julian Mercer（前台接待） |
| **客户** | `customer@luxury.com` | `customer123` | Eleanor Vance（优选俱乐部会员） |

---

## 🚀 安装与启动说明

### 环境要求
- Java 21
- Node.js 与 npm（前端依赖已安装在 `frontend/node_modules`）
- 项目内已包含便携版 Maven（`tools/apache-maven-3.9.9`）与 MariaDB（`tools/mariadb-11.4.2-winx64`），无需全局安装

### 方式一：一键启动（推荐）
1. 双击项目根目录的 `start.cmd`，或在 PowerShell 中执行：
   ```powershell
   .\start.ps1
   ```
   脚本会依次启动数据库、后端和前端，并等待端口就绪。
2. 浏览器访问 `http://localhost:5173`。
3. 关闭时双击 `stop.cmd`，或执行：
   ```powershell
   .\stop.ps1
   ```

运行日志位于 `.tmp\logs`。

### 方式二：手动启动
需要分别打开三个终端窗口，均在项目根目录执行：

1. **启动数据库**
   ```powershell
   .\tools\mariadb-11.4.2-winx64\bin\mariadbd.exe --defaults-file=".\tools\mariadb-data\my.ini" --console
   ```
2. **启动后端（JSP/Tomcat，端口 8081）**
   ```powershell
   $env:JAVA_HOME='C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot'
   .\tools\apache-maven-3.9.9\bin\mvn.cmd -s tools\maven-settings.xml -f backend-jsp\pom.xml clean package -DskipTests
   Remove-Item -Recurse -Force .\tools\tomcat\apache-tomcat-10.1.34\webapps\ROOT -ErrorAction SilentlyContinue
   Copy-Item .\backend-jsp\target\ROOT.war .\tools\tomcat\apache-tomcat-10.1.34\webapps\ROOT.war -Force
   $env:CATALINA_HOME="$PWD\tools\tomcat\apache-tomcat-10.1.34"
   $env:CATALINA_BASE=$env:CATALINA_HOME
   .\tools\tomcat\apache-tomcat-10.1.34\bin\catalina.bat run
   ```
   后端地址为 `http://localhost:8081/api`；数据库连接可通过 `DB_URL`、`DB_USER`、`DB_PASSWORD` 环境变量覆盖。
3. **启动前端**
   ```powershell
   cd frontend
   npm run dev
   ```

数据库为 `luxury_resort_db`。JSP 后端首次启动时会执行 `schema.sql` 建表，并在空库时导入 `seed.sql` 种子数据（已存在数据时跳过）。

> 注意：本地开发请使用 `localhost` 访问前端。后端 CORS 允许来源可通过环境变量 `APP_CORS_ALLOWED_ORIGINS` 配置，默认放行 `http://localhost:5173`。

---

## 🐳 Docker 部署（云服务器）

项目已提供 Docker Compose 编排，一条命令即可在云服务器上启动完整系统（前端 + 后端 + 数据库）。

### 架构说明

```
浏览器 ──▶ frontend (Nginx :80)
                │  /api/* 反向代理
                ▼
            backend (JSP/Tomcat :8080)
                │  JDBC
                ▼
            db (MariaDB :3306)
```

- 仅 `frontend` 对外暴露端口（默认 80），后端与数据库只在容器内部通信。
- 前端接口使用同源 `/api`，由 Nginx 转发到后端，不存在跨域问题。
- 数据库数据保存在命名卷 `db_data` 中，重建容器不会丢失。

### 环境要求

- 云服务器已安装 Docker 与 Docker Compose v2（`docker compose version` 可用）
- 服务器安全组/防火墙放行对外端口（默认 80）

### 一键启动

```bash
# 1. 将项目上传或克隆到服务器
cd Hotel-Booking

# 2. 可选：自定义配置（不设置则使用默认值）
export DB_ROOT_PASSWORD='请替换为强密码'
export APP_PORT=80

# 3. 构建并后台启动
docker compose up -d --build

# 4. 查看运行状态与日志
docker compose ps
docker compose logs -f backend
```

启动完成后访问 `http://服务器IP/`（若 `APP_PORT=8080` 则访问 `http://服务器IP:8080/`）。
首次启动会自动建表并写入种子数据，登录账号见上方「默认测试账号」。

### 可配置环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `APP_PORT` | `80` | 前端对外映射端口 |
| `DB_ROOT_PASSWORD` | `Khaviya@2003` | 数据库 root 密码，**上线前务必修改** |
| `DB_NAME` | `luxury_resort_db` | 数据库名称 |
| `APP_CORS_ALLOWED_ORIGINS` | `*` | 后端允许的跨域来源，逗号分隔；同源反代下一般无需修改 |

### 常用运维命令

```bash
docker compose logs -f            # 查看全部服务日志
docker compose restart backend    # 重启后端
docker compose down               # 停止并移除容器（保留数据库数据）
docker compose down -v            # 停止并删除数据库数据卷（谨慎）
```

### 更新部署

```bash
git pull
docker compose up -d --build
```

> 提示：若服务器已有 Nginx/HTTPS 域名，可将 `APP_PORT` 改为 `8081` 等内部端口，再由现有 Nginx 反向代理并配置证书。

---

## 🔍 新旧后端契约测试

仓库保留旧 Spring Boot 后端（`backend/`）用于对照与回滚。需要验证新版 JSP 后端契约时：

1. 启动旧后端（8080）：
   ```powershell
   java -jar backend\target\resort-management-0.0.1-SNAPSHOT.jar
   ```
2. 启动新后端（8081）：执行 `.\start.ps1`，或按上方「手动启动」部署 Tomcat。
3. 运行对照脚本：
   ```powershell
   .\contract-test.ps1
   ```
   脚本会以客户/管理员身份登录，逐字节比对 22 个只读接口的状态码与响应体（自动归一化主机地址与集合顺序），任一差异都会返回非零退出码。
