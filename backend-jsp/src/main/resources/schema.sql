/*!999999\- enable the sandbox mode */ 
-- 【文件导读】schema.sql —— JSP 主站（backend-jsp）的数据库建表脚本，共 13 张表（全部是 CREATE TABLE，没有 INSERT）
-- 1. 谁执行它：Tomcat 启动 Web 应用时，监听器 DataSourceListener.contextInitialized 先创建 HikariCP 连接池；若 AppConfig.initSchema() 为 true（配置键 APP_INIT_SCHEMA，默认 true），就调用 SchemaInitializer.initialize(dataSource)。
-- 本文件不是人工在 Navicat 里点的，而是程序从 classpath（源码在 src/main/resources，打包后在 WEB-INF/classes）按 UTF-8 读出字符串来执行的。
-- 2. 什么时候执行：只在「空库首次启动」真正建表。SchemaInitializer 先执行 SELECT 1 FROM users LIMIT 1 探测：查询成功（users 表已存在）就打印跳过日志并直接 return；查询抛 SQLException（典型是 users 表不存在）才依次执行本文件和 seed.sql。
-- 所以第二次启动不会重复建表，也不会清掉已有数据；本文件全部写成 CREATE TABLE IF NOT EXISTS，本身没有 DROP TABLE，重复执行也不会删表。
-- 3. 执行顺序与解析：先本文件（建表），后 seed.sql（灌数据）——seed 里全是 INSERT，表必须先存在。SchemaInitializer.stripComments 会把以 --、#、/*!、/*M! 开头的整行丢掉，再用 splitStatements 按分号切成单条 SQL 逐条 statement.execute；
-- 因此本文件的 -- 注释行不会被发给数据库。每条语句独立自动提交，没有整体事务；某条失败只记 warn 并继续执行下一条。
-- 4. 失败影响：连接不上数据库或脚本读不到，应用启动直接失败（DataSourceListener 会关闭连接池并抛异常）；若某条 CREATE TABLE 失败（如权限不足），会留下缺表的不完整库，之后页面查相关表报 500，需看日志里的 schema.sql statement failed 并重建空库。
-- 5. 表关系地图（读表前先看）：
-- users（账号中心）1 ──< N bookings N >── 1 rooms N >── 1 hotels；hotels 1 ──< N rooms N >── 1 room_categories；rooms N ──< room_amenities >── N amenities（多对多）
-- bookings 1 ── 1 payments（booking_id 唯一索引保证一单最多一条支付）；users N ──< favorites >── N hotels（联合唯一索引防重复收藏）
-- users 1 ──< N reviews N >── 1 hotels；users 1 ──< N notifications；hotels 1 ──< N staff（assigned_hotel 外键）；promotions 是独立优惠活动表，不被外键引用。
-- 6. 字段类型速查：bigint(20) 是 64 位整数（对应 Java long）；decimal(10,2) 是总长 10 位、2 位小数的精确金额（对应 BigDecimal，不能换 double，否则有舍入误差）；datetime(6) 精确到微秒；
-- date 只有年月日（入住/离店用它）；bit(1) 存 0/1（通知是否已读）；enum(...) 只能取列出的字符串之一；NOT NULL 必填、DEFAULT NULL 可不填。
-- ENGINE=InnoDB 支持事务、行锁和外键；utf8mb4 能存中文和 emoji；utf8mb4_unicode_ci 比较时不区分大小写（所以邮箱唯一索引把 Admin@x 与 admin@x 视为重复）。
-- 7. 与 database/luxury_resort_db.sql 的关系：那个文件是 mysqldump 完整导出（含 LOCK/ALTER 和数据），本文件是其中「建表部分」的独立副本，字段、索引、外键与完整导出一致，供 JSP 主站空库自动初始化；对照版 backend/（Spring Boot）用 JPA 实体映射同一套表。
-- 8. 约束名为什么有乱码：UKbe8...、FKeyog2...、FKc52... 这类名字是对照版 JPA/Hibernate 自动生成约束时产生的，本身没有业务含义；手工命名的 idx_hotel_city、uk_favorites_user_hotel 等看名字就知道用途。
-- 老师可能追问：为什么外键不写 ON DELETE CASCADE？——这里默认 RESTRICT，只要还有房间/订单/评价引用酒店，就删不掉酒店，避免误删产生孤儿数据；删除房间时 RoomDao 也是先删 room_amenities 再删 rooms。
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*M!100616 SET @OLD_NOTE_VERBOSITY=@@NOTE_VERBOSITY, NOTE_VERBOSITY=0 */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【开头 1~9 行的导出残留说明】这些行不是建表逻辑，而是 mysqldump / MySQL Shell 生成的会话设置，SchemaInitializer 会把 /*! 和 /*M! 开头的整行丢掉：
-- /*!999999\- enable the sandbox mode */ —— 版本号 999999 大于任何 MySQL 版本，普通服务器把它当普通注释忽略；这是 MySQL Shell 的沙箱模式标记。
-- /*!40101 SET @OLD_TIME_ZONE=@@TIME_ZONE */; 与 /*!40103 SET TIME_ZONE='+00:00' */; —— 先把原会话时区存进 @OLD_TIME_ZONE，再临时设 UTC，避免导出的 datetime 字面量受本机时区影响；文件末尾恢复。
-- /*!40014 SET @OLD_UNIQUE_CHECKS=..., UNIQUE_CHECKS=0 */; 与 FOREIGN_KEY_CHECKS=0 —— 导出/导入期间临时关闭唯一检查和外键检查，让数据可按表名字母序写入（子表可能先于父表）；文件末尾恢复。
-- /*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */; —— 临时设置 SQL 模式：显式插入 id=0 时保留 0、不自动生成新 id（seed 没有 id=0，但导出工具默认会带）。
-- /*!40101 SET @saved_cs_client = @@character_set_client */; 与 SET character_set_client = utf8 —— 告诉服务器客户端按 utf8 发送 SQL，导出结束后恢复。
-- 说明：/*! ... */ 叫「版本化注释」，MySQL 会执行其中版本号不高于自身版本的语句；/*M!100616 ... */ 是 MariaDB 专属注释，MySQL 直接忽略。
-- SchemaInitializer 丢掉这些行后，真正生效的会话设置由它自己执行：先 SET FOREIGN_KEY_CHECKS=0，跑完 schema.sql 和 seed.sql 再恢复为 1。
-- 【表 amenities：设施字典表】房间可享受的设施名称（如 High-Speed WiFi、Infinity Pool Access），属于「字典/主数据」表。
-- 它本身不记录哪间房有什么；哪间房配哪些设施由中间表 room_amenities 保存，形成 rooms 与 amenities 的多对多关系。
-- 业务入口：酒店详情页房型卡片上的设施标签（RoomDao.attachAmenities 联表查出 amenity_name）；管理员编辑房间设施时 RoomDao.setAmenities 按名称查找或新建这里的一行。
-- 老师可能追问：为什么设施不直接在 rooms 里放一个逗号分隔的字符串？——单独建表符合第一范式、便于统计「哪些房有泳池」，也避免字符串重复和拼写不一致；多对多必须用中间表。
-- AUTO_INCREMENT=9 是导出时记录的下一个自增起点（当时最大 id 为 8），而 seed.sql 实际写到 id=11；MySQL 遇到更大的显式 id 会自动把计数器推进到 max+1，不会冲突。
CREATE TABLE IF NOT EXISTS `amenities` (
  -- amenity_id：设施主键，bigint(20) 自增。插入时不传，由 MySQL 自动分配；room_amenities.amenity_id 外键引用它。
  `amenity_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- amenity_name：设施名称，varchar(50) 必填。唯一索引 UKbe8... 保证同名设施只有一条（RoomDao.findOrCreateAmenity 先按名称查、查不到再插入，靠这个唯一约束兜底防重复）。
  `amenity_name` varchar(50) NOT NULL,
  -- 主键：唯一标识一种设施。
  PRIMARY KEY (`amenity_id`),
  -- 唯一索引 UKbe8...（amenity_name）：不允许出现两个完全同名的设施；注意 'WiFi' 与 'High-Speed WiFi' 是不同字符串，所以 seed 里两条可以同时存在。
  UNIQUE KEY `UKbe8trq6t1oqf3pggbj934s9kj` (`amenity_name`)
-- 存储引擎 InnoDB（支持事务/行锁/外键）、字符集 utf8mb4、排序规则 utf8mb4_unicode_ci；AUTO_INCREMENT=9 的含义见上方表注释。
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 bookings：预订订单表】整个系统的业务核心，一行代表「某位用户订了某间房、某段日期、住几晚、总价多少、现在处于什么状态」。
-- 外键：user_id → users.id（谁下的单）；room_id → rooms.room_id（订的是哪间房）。订单不直接存 hotel_id，酒店要通过 bookings → rooms → hotels 两级关联才能得到（房间属于酒店）。
-- 业务入口：book.jsp 支付向导 POST /api/bookings 创建 PENDING 订单（BookingService.createBooking）；/dashboard 查看「我的订单」；staff-dashboard 办理入住/退房（PUT /api/bookings/{id}/status）；
-- 用户点「取消预订」（PUT /api/bookings/{id}/cancel）把状态改为 CANCELLED，并联动支付退款、房态刷新和站内通知。
-- 状态枚举 booking_status（5 选 1、必填）：PENDING 待支付 → CONFIRMED 已确认（支付成功）→ CHECKED_IN 已入住 → COMPLETED 已完成（退房）；PENDING 或 CONFIRMED 还可以转 CANCELLED 已取消；
-- CANCELLED 和 COMPLETED 是终点，不能再变。状态机写在 BookingRules.isAllowedTransition，PaymentService 负责 PENDING → CONFIRMED。
-- 哪些订单占房：只有 PENDING、CONFIRMED、CHECKED_IN 参与「同房间日期冲突」判断（BookingRules.OCCUPYING_STATUS_FILTER）；CANCELLED/COMPLETED 不占房，取消后同一日期马上可以再订。
-- 日期口径「左闭右开」：check_in_date 当天算住宿，check_out_date 当天不算。例：12-06 入住、12-09 离店住 3 晚（12-06、12-07、12-08），12-09 当天房间可卖给下一位客人，
-- 所以「前一位客人 12-09 退房、新客人 12-09 入住」不算冲突（冲突公式：已有入住 < 新离店 且 已有离店 > 新入住）。
-- 金额口径：total_amount = rooms.price_per_night × 晚数；若下单时带优惠码，再乘 (1 - discount_percentage/100)。例：seed 订单 1 用房间 2（340.00 元/晚）住 3 晚 = 1020.00 元。
CREATE TABLE IF NOT EXISTS `bookings` (
  -- booking_id：订单主键，自增；支付、退款、通知文案里的 Booking ID #7 就是它。
  `booking_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- booking_date：下单时间（datetime(6)），可空；注意它不是入住日期，入住/离店看下面两列；订单列表按它倒序，最新订单排最前。
  `booking_date` datetime(6) DEFAULT NULL,
  -- booking_status：订单状态枚举 CANCELLED/CHECKED_IN/COMPLETED/CONFIRMED/PENDING，必填；含义与流转见上方状态机，普通索引 idx_booking_status 加速按状态筛选和统计。
  `booking_status` enum('CANCELLED','CHECKED_IN','COMPLETED','CONFIRMED','PENDING') NOT NULL,
  -- check_in_date：入住日期（date，只有年月日），必填；入住当天可以办理入住；待支付订单的入住日早于今天就视为过期，不能再支付。
  `check_in_date` date NOT NULL,
  -- check_out_date：离店日期（date），必填且必须晚于入住日；当天不计住宿也不计费，BookingRules.nightsBetween 用它减 check_in_date 得到晚数。
  `check_out_date` date NOT NULL,
  -- guest_count：入住人数，int 必填；下单时校验不能超过房间 capacity（例如房间 1 容量 2 人，就不能填 3 人）。
  `guest_count` int(11) NOT NULL,
  -- total_amount：订单总金额 decimal(10,2) 必填；下单时按房价×晚数（及优惠）算好存入；支付时前端传来的金额必须与它数值相等，PaymentService 以数据库金额为准，防止改价。
  `total_amount` decimal(10,2) NOT NULL,
  -- room_id：外键 → rooms.room_id，必填；决定住哪间房、属于哪家酒店、每晚价格多少。
  `room_id` bigint(20) NOT NULL,
  -- user_id：外键 → users.id，必填；下单用户。管理员可替任意用户下单，其他角色只能给自己下单，权限在 BookingServlet 校验。
  `user_id` bigint(20) NOT NULL,
  -- 主键 booking_id。
  PRIMARY KEY (`booking_id`),
  -- 普通索引（user_id）：外键列需要索引，按用户查「我的订单」时加速；名字 FKeyog2... 是 JPA 自动生成的外键索引名，与下面的外键约束同名。
  KEY `FKeyog2oic85xg7hsu2je2lx3s6` (`user_id`),
  -- 联合普通索引（room_id, check_in_date, check_out_date）：下单查日期冲突的 SQL 是 WHERE room_id = ? AND check_in_date < ? AND check_out_date > ?，先按 room_id 定位再比日期，正好命中这个索引。
  KEY `idx_booking_room_dates` (`room_id`,`check_in_date`,`check_out_date`),
  -- 普通索引（booking_status）：按状态筛选订单、统计各状态数量时加速。
  KEY `idx_booking_status` (`booking_status`),
  -- 外键：user_id 必须在 users.id 中存在；默认 RESTRICT，有订单的用户不能直接删除。
  CONSTRAINT `FKeyog2oic85xg7hsu2je2lx3s6` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  -- 外键：room_id 必须在 rooms.room_id 中存在；有订单的房间不能直接删除（RoomDao 删房间时只先删 room_amenities，仍被订单引用时数据库会拦下）。
  CONSTRAINT `FKrgoycol97o21kpjodw1qox4nc` FOREIGN KEY (`room_id`) REFERENCES `rooms` (`room_id`)
-- InnoDB / utf8mb4 / utf8mb4_unicode_ci；AUTO_INCREMENT=12 表示导出时下一个订单号是 12（seed 写入了 id 1~11）。
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 favorites：用户收藏（心愿单）表】一行表示「某用户收藏了某家酒店」，是 users 与 hotels 的多对多连接表。
-- 业务入口：酒店详情页右上角爱心按钮 → POST/DELETE /api/favorites/{hotelId}（FavoriteServlet → FavoriteService）；/dashboard 的「我的收藏」按 created_at 倒序展示。
-- 为什么用连接表：一个用户可收藏多家酒店，一家酒店也可被多人收藏，多对多必须拆成两个一对多；如果直接在 hotels 加 user_id，一家酒店就只能被一个人收藏。
-- 唯一索引 uk_favorites_user_hotel（user_id, hotel_id）：同一用户对同一家酒店最多一条记录，重复点收藏不会插入两行；FavoriteService.addFavorite 先查再插，唯一索引作为并发兜底。
-- 注意：seed.sql 没有往 favorites 插任何数据，所以新库启动后收藏是空的；AUTO_INCREMENT=4 只是说明导出前曾插入过 3 条收藏记录、后来被删除（自增计数器不回头）。
CREATE TABLE IF NOT EXISTS `favorites` (
  -- favorite_id：收藏记录主键，自增；业务上按 user_id + hotel_id 定位，这个 id 主要用于保证每行唯一。
  `favorite_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- created_at：收藏时间（datetime(6)），插入时写当前时间；FavoriteService.getFavoriteHotelIds 按它倒序，最近收藏的排最前。
  `created_at` datetime(6) DEFAULT NULL,
  -- hotel_id：外键 → hotels.hotel_id，必填，被收藏的酒店。
  `hotel_id` bigint(20) NOT NULL,
  -- user_id：外键 → users.id，必填，收藏人；联合唯一索引的第一列就是它。
  `user_id` bigint(20) NOT NULL,
  -- 主键 favorite_id。
  PRIMARY KEY (`favorite_id`),
  -- 联合唯一索引 uk_favorites_user_hotel（user_id, hotel_id）：同一用户-酒店组合只能出现一次；最左列是 user_id，按用户查收藏列表时也能用上它。
  UNIQUE KEY `uk_favorites_user_hotel` (`user_id`,`hotel_id`),
  -- 普通索引（hotel_id）：外键列需要索引；删除酒店或统计某酒店被收藏次数时加速。
  KEY `FKqa4ycc3qde1un6g79ycq24766` (`hotel_id`),
  -- 外键：user_id 必须在 users.id 中存在；用户注销前要先清理其收藏。
  CONSTRAINT `FKk7du8b8ewipawnnpg76d55fus` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  -- 外键：hotel_id 必须在 hotels.hotel_id 中存在；被收藏的酒店不能直接删除。
  CONSTRAINT `FKqa4ycc3qde1un6g79ycq24766` FOREIGN KEY (`hotel_id`) REFERENCES `hotels` (`hotel_id`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=4 表示导出时下一个收藏 id 是 4（seed 无收藏行，首次收藏会从 4 开始）。
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 hotels：酒店表】一行是一家酒店的基本信息；首页卡片、搜索、酒店详情页、后台酒店管理都读它。
-- 与房间的关系是 1:N：一家酒店有多间房（rooms.hotel_id 外键指回来）；房型分类 room_categories 是全局字典，不挂在酒店下。
-- 双语字段成对出现：hotel_name/description/address/city/country 是英文，带 _zh 后缀的是中文；页面按当前语言选显示（HotelDTO 同时带两套，JSP/JS 用 hotelName 或 hotelNameZh）。
-- 特别说明 country 列：seed 里它实际存的是「城市下的区」（如 Pudong New Area、Nanshan District），country_zh 存中文区名（浦东新区、南山区）；
-- 首页搜索的 country 条件（HotelDao.search 的 LOWER(h.country) LIKE ?）实际就是按这个区名过滤，答辩时不要把它当成「国家」举例。
-- star_rating：页面显示的星级/评分，double 可空；seed 里是 4.7~4.9 的手工展示值，只有通过 ReviewService 新增/删除评价时才会按 reviews.rating 平均值重算并覆盖（保留一位小数）。
-- 业务入口：首页/酒店列表（ViewServlet.home、HotelServlet /api/hotels、/api/hotels/search）、酒店详情页 /hotel/{id}、管理员后台新增/编辑/删除酒店（HotelDao）。
CREATE TABLE IF NOT EXISTS `hotels` (
  -- hotel_id：酒店主键，自增；rooms.hotel_id、favorites.hotel_id、reviews.hotel_id、staff.assigned_hotel 都引用它。
  `hotel_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- address：英文地址，varchar(255) 必填；例：No. 1 Century Avenue, Pudong New Area, Shanghai。
  `address` varchar(255) NOT NULL,
  -- city：英文城市名，varchar(100) 必填；普通索引 idx_hotel_city 加速按城市搜索（如 Shanghai、Beijing）。
  `city` varchar(100) NOT NULL,
  -- contact_number：前台联系电话，varchar(20) 可空；例：+86 138 1688 3721。
  `contact_number` varchar(20) DEFAULT NULL,
  -- country：英文地区/区名，varchar(100) 必填；seed 里存的是区（Pudong New Area 等），普通索引 idx_hotel_country 供 HotelDao.search 的 country 条件匹配。
  `country` varchar(100) NOT NULL,
  -- created_at：酒店记录创建时间（datetime(6)），可空；seed 里统一为 2026-12-06 03:03:46。
  `created_at` datetime(6) DEFAULT NULL,
  -- description：英文介绍，text 可空；酒店详情页展示。
  `description` text DEFAULT NULL,
  -- email：酒店联系邮箱，varchar(100) 可空；只是展示用联系方式，不参与登录，也不与 users.email 建外键（seed 里的 @lantinghotel.com 邮箱不能当账号登录）。
  `email` varchar(100) DEFAULT NULL,
  -- hotel_name：英文酒店名，varchar(100) 必填；例：Weimingsong Pudong。
  `hotel_name` varchar(100) NOT NULL,
  -- image：酒店封面图路径，varchar(255) 可空；seed 用 /hotels/weimingsong.jpg 这类项目内静态图片路径。
  `image` varchar(255) DEFAULT NULL,
  -- star_rating：评分/星级，double 可空；seed 为 4.7~4.9，新增或删除评价后由 ReviewService 重算为评价平均分。
  `star_rating` double DEFAULT NULL,
  -- address_zh：中文地址，varchar(255) 可空；例：上海市浦东新区世纪大道1号。
  `address_zh` varchar(255) DEFAULT NULL,
  -- city_zh：中文城市名，varchar(100) 可空；例：上海。
  `city_zh` varchar(100) DEFAULT NULL,
  -- country_zh：中文区名，varchar(100) 可空；例：浦东新区（对应 country 列）。
  `country_zh` varchar(100) DEFAULT NULL,
  -- description_zh：中文介绍，text 可空；中文界面下显示。
  `description_zh` text DEFAULT NULL,
  -- hotel_name_zh：中文酒店名，varchar(100) 可空；例：浦东新区未名颂。
  `hotel_name_zh` varchar(100) DEFAULT NULL,
  -- 主键 hotel_id。
  PRIMARY KEY (`hotel_id`),
  -- 普通索引 idx_hotel_city（city）：按城市搜索酒店时加速；搜索用 LOWER(city) LIKE，前缀模糊匹配不一定完全走索引，但小数据量足够。
  KEY `idx_hotel_city` (`city`),
  -- 普通索引 idx_hotel_country（country）：按地区/区名搜索时加速。
  KEY `idx_hotel_country` (`country`)
-- InnoDB / utf8mb4 / utf8mb4_unicode_ci；AUTO_INCREMENT=9 表示导出时下一个酒店 id 是 9（seed 写入 id 1~8）。
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 notifications：站内通知表】一行是发给某个用户的一条站内消息；导航栏铃铛未读数、通知下拉列表都来自这里。
-- 外键 user_id → users.id（收件人）。它不保存 booking_id，订单号只写在 message 文本里（如 Booking ID #5 status updated to CANCELLED.）。
-- 谁写入：BookingService / PaymentService 在下单、支付、状态变更、取消退款、管理员退款的同一个事务里调用 NotificationDao.insert；
-- 新订单和状态变化还会通过 safeNotifyAdminsAndStaff 通知所有 ADMIN（users.role='ADMIN'）以及「staff.assigned_hotel = 该房间所属酒店」且能在 users 表按邮箱对上的员工。
-- title 是代码里的固定常量，页面按标题翻译成中文/显示图标，常见取值：
-- New Booking Reservation（下单待支付，支付成功后会被 deletePendingPaymentNotifications 删掉）；
-- Booking Payment Confirmed（支付成功）；New Booking Created（通知管理员/员工有新订单）；
-- Booking Status Updated（通知用户订单状态变了）；Booking Status Changed（通知管理员/员工订单状态变了）；
-- Booking Refund Processed（用户取消已支付订单时自动退款）；Refund Processed（管理员调退款接口退款）。
-- 业务入口：GET /api/notifications/user/{userId}（app.js 每 10 秒轮询刷新铃铛）、PATCH /api/notifications/{id}/read 单条已读、全部已读；ViewServlet 首屏把列表和未读数放进 request 给导航栏。
-- seed 有 173 条通知，id 从 2 到 187 且有跳号，是运行演示时产生的历史记录：例如用户 3 的订单 4/5/6/7 与用户 30 的订单 8~11 的下单、支付、取消、退款通知；
-- 通知里还出现 Booking ID #12~#17，但 bookings 表只有 1~11 行，说明这份数据是运行过的库的导出快照（后来的订单被删或未导出）；因为 notifications 不引用 booking_id，所以不影响外键。
-- AUTO_INCREMENT=106 小于 seed 最大 id 187：MySQL 插入更大的显式 id 后会自动把计数器推到 188，下一条新通知从 188 开始。
CREATE TABLE IF NOT EXISTS `notifications` (
  -- notification_id：通知主键，自增；markRead 按它定位单条通知。
  `notification_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- created_at：通知生成时间（datetime(6)），可空；列表按它倒序（最新在前）。
  `created_at` datetime(6) DEFAULT NULL,
  -- message：通知正文，text 必填；含客人姓名、房号、金额、订单号等，由业务代码拼好写入。
  `message` text NOT NULL,
  -- read_status：是否已读，bit(1) 必填；0=未读（新通知默认 0，铃铛显示红点），1=已读（点对勾后 NotificationDao.markRead 改成 1）。
  `read_status` bit(1) NOT NULL,
  -- title：通知标题，varchar(100) 必填；取值见上方标题清单，前端按标题翻译成中文。
  `title` varchar(100) NOT NULL,
  -- user_id：外键 → users.id，必填，收件人；管理员、酒店员工、下单用户各自收到独立的一行。
  `user_id` bigint(20) NOT NULL,
  -- 主键 notification_id。
  PRIMARY KEY (`notification_id`),
  -- 普通索引（user_id）：外键列索引，按用户查通知（WHERE user_id = ? ORDER BY created_at DESC）时加速。
  KEY `FK9y21adhxn0ayjhfocscqox7bh` (`user_id`),
  -- 外键：user_id 必须在 users.id 中存在；有通知的用户不能直接删除。
  CONSTRAINT `FK9y21adhxn0ayjhfocscqox7bh` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=106 是导出时计数器快照，seed 写入 id 187 后会自动变成 188。
) ENGINE=InnoDB AUTO_INCREMENT=106 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 payments：支付记录表】一行代表某笔订单的一次模拟支付结果（系统没有接真实银行，支付成功只是校验通过后改数据库，不会真的扣钱）。
-- 与 bookings 是 1:1：booking_id 上有唯一索引 UKnusc...，一个订单最多一条支付记录；重试支付时 PaymentService 会把旧的 PENDING/FAILED 行更新为 COMPLETED，而不是再插一行。
-- transaction_id 也有唯一索引：交易号全局不能重复；PaymentService 生成规则是 TXN- + UUID 随机串前 12 位，例如 TXN-1F58CCA1-381。
-- payment_status 枚举（4 选 1、必填）：COMPLETED 已支付成功；REFUNDED 已退款（订单取消或管理员退款后变成它，AnalyticsService 统计营收时只 SUM COMPLETED）；
-- PENDING 处理中（当前主流程直接写 COMPLETED，枚举保留给未来/历史数据）；FAILED 失败（取消一个待支付记录时会改成它）。
-- payment_method 是 varchar(50) 自由文本，不是枚举；seed 里有 FriMi、Dialog ezCash、mCash（早期模板的斯里兰卡钱包）、Bank Transfer、Alipay、WeChat Pay；
-- 当前页面可选 Alipay / WeChat Pay / UnionPay 等，后端只对 UnionPay 校验卡号长度和 CVV 长度，不保存卡号和 CVV（表里没有这两列）。
-- 业务入口：POST /api/payments 支付（PaymentService.processPayment）、GET /api/payments 管理员查看全部、GET /api/payments/booking/{id} 按订单查、
-- POST /api/payments/{id}/refund 管理员退款；用户自己在 /dashboard 取消已支付订单时，由 BookingService.handleCancellationPayment 把这里改成 REFUNDED。
CREATE TABLE IF NOT EXISTS `payments` (
  -- payment_id：支付记录主键，自增；退款接口 /api/payments/{id}/refund 的 {id} 就是它。
  `payment_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- amount：支付金额 decimal(10,2) 必填；必须与 bookings.total_amount 相等（PaymentService 用 compareTo 比较数值，900 和 900.00 视为相等）。
  `amount` decimal(10,2) NOT NULL,
  -- payment_date：支付时间（datetime(6)），可空；seed 里比同一订单的 booking_date 晚几毫秒到几十毫秒。
  `payment_date` datetime(6) DEFAULT NULL,
  -- payment_method：支付方式，varchar(50) 必填，自由文本；如 Alipay、WeChat Pay、UnionPay、Bank Transfer。
  `payment_method` varchar(50) NOT NULL,
  -- payment_status：支付状态枚举 COMPLETED/FAILED/PENDING/REFUNDED，必填；营收统计只累加 payment_status='COMPLETED' 的金额。
  `payment_status` enum('COMPLETED','FAILED','PENDING','REFUNDED') NOT NULL,
  -- transaction_id：交易流水号，varchar(100) 可空但有唯一索引；页面收据上的 invoice-ref 就是它；seed 里 1~3 号是 TXN-SEED-SL-01~03，4~11 号是运行时生成的 TXN-XXXXXXXX-XXX。
  `transaction_id` varchar(100) DEFAULT NULL,
  -- booking_id：外键 → bookings.booking_id，必填且有唯一索引，保证一个订单最多一条支付记录（重试时复用旧行）。
  `booking_id` bigint(20) NOT NULL,
  -- 主键 payment_id。
  PRIMARY KEY (`payment_id`),
  -- 唯一索引（booking_id）：实现「订单 : 支付 = 1 : 1」；PaymentService 按订单号查支付记录时最多返回一行。
  UNIQUE KEY `UKnuscjm6x127hkb15kcb8n56wo` (`booking_id`),
  -- 唯一索引（transaction_id）：交易流水号全局唯一，避免两张支付单出现同一个收据编号；多个 NULL 不受影响。
  UNIQUE KEY `UKlryndveuwa4k5qthti0pkmtlx` (`transaction_id`),
  -- 外键：booking_id 必须在 bookings.booking_id 中存在；有支付记录的订单不能直接删除。
  CONSTRAINT `FKc52o2b1jkxttngufqp3t7jr3h` FOREIGN KEY (`booking_id`) REFERENCES `bookings` (`booking_id`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=12 表示导出时下一个支付 id 是 12（seed 写入 id 1~11）。
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 promotions：优惠活动/优惠码表】管理员在后台「优惠券管理」维护的活动；顾客在 /book 预订向导第 3 步输入优惠码时校验并打折。
-- 注意：系统没有单独的 code 列，优惠码就是 title（活动标题），匹配时忽略大小写（LOWER(title) = LOWER(?)）；所以 seed 的标题直接写成 WELCOME10、LUXURY25 这种码。
-- discount_percentage：折扣百分比 decimal(5,2)，10.00 表示减 10%（原价 1000 → 900），不是「打 10 折」；下单时总价 × (1 - discount_percentage/100)。
-- status 是 varchar(20) 不是枚举：管理端下拉只给 ACTIVE（生效）和 EXPIRED（已过期）；列表里的 UPCOMING（未开始）是按 start_date 与今天比较实时推导的展示状态，不写回数据库。
-- 日期校验的真实边界：GET /api/promotions/verify/{code} 会检查「未开始返回 400；已过期则把 status 改成 EXPIRED 并返回 400」；
-- 但下单 POST /api/bookings 调用的 BookingService.findActivePromotion 只按标题匹配且 status='ACTIVE'，不检查 start_date/end_date——这是当前实现的简化，答辩要如实说明。
-- seed 两条活动在 2026-12-21 这天都在有效期内：WELCOME10（2026-11-06 ~ 2027-06-06，减 10%）、LUXURY25（2026-12-01 ~ 2027-01-05，减 25%）。
CREATE TABLE IF NOT EXISTS `promotions` (
  -- promotion_id：活动主键，自增；后台编辑/删除 /api/promotions/{id} 用它。
  `promotion_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- discount_percentage：折扣百分比 decimal(5,2) 必填，业务取值 0~100；10.00 表示减 10%，25.00 表示减 25%。
  `discount_percentage` decimal(5,2) NOT NULL,
  -- end_date：活动结束日期 date 必填；verifyPromoCode 判断「今天晚于结束日」即过期，并把 status 回写成 EXPIRED。
  `end_date` date NOT NULL,
  -- start_date：活动开始日期 date 必填；今天早于它时 verify 返回 400 未开始，列表展示为 UPCOMING。
  `start_date` date NOT NULL,
  -- status：活动状态 varchar(20) 必填；ACTIVE 可用、EXPIRED 已过期；不是数据库枚举、没有 CHECK 约束，靠代码和后台下拉框约束。
  `status` varchar(20) NOT NULL,
  -- title：活动标题，varchar(100) 必填，同时充当优惠码（无独立 code 列）；匹配忽略大小写，seed 里是 WELCOME10、LUXURY25。
  `title` varchar(100) NOT NULL,
  -- 主键 promotion_id。
  PRIMARY KEY (`promotion_id`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=3 表示导出时下一个活动 id 是 3（seed 写入 id 1~2）。
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 reviews：酒店评价表】一行是某位用户对某家酒店的一条评分与评论；酒店详情页的「住客评价」列表和平均分都来自这里。
-- 外键：user_id → users.id（评价人）、hotel_id → hotels.hotel_id（被评价酒店）；评价挂在酒店上，不直接挂房间或订单。
-- 资格规则：ReviewService.submitReview 要求该用户在这家酒店至少有一条 booking_status='COMPLETED' 的订单（bookings JOIN rooms 再按 r.hotel_id 过滤），否则 400；
-- 所以 seed 两条评价是配套的：评价 1（用户 3 → 酒店 1，5 分）对应用户 3 的已完成订单 1；评价 2（用户 4 → 酒店 3，4 分）对应用户 4 的已完成订单 2。
-- rating：int 必填，业务上 1~5 分（服务层没有校验范围，依赖前端弹窗默认 5 星和数据库 NOT NULL）；comment 可空；created_date 由服务端写当前时间。
-- 写入/删除评价会在同一个事务里重算该酒店平均分并 UPDATE hotels.star_rating；但 seed 里酒店星级（4.9、4.7）与这两条评价的平均分（5.0、4.0）不一致，因为 star_rating 是手工展示值，只有再次增删评价才会被覆盖。
-- seed 的评论文字是英文模板（提到 Dambulla 等斯里兰卡地名），属于早期项目遗留的演示文案，不代表酒店实际位置。
CREATE TABLE IF NOT EXISTS `reviews` (
  -- review_id：评价主键，自增；DELETE /api/reviews/{id} 用它。
  `review_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- comment：评价正文，text 可空；页面按用户选择的语言展示原文。
  `comment` text DEFAULT NULL,
  -- created_date：评价时间（datetime(6)），可空；提交时由 ReviewService 写服务器当前时间，列表按时间倒序。
  `created_date` datetime(6) DEFAULT NULL,
  -- rating：评分，int 必填；业务约定 1~5 分，ReviewService 重算酒店平均分时对所有 rating 求平均并保留一位小数。
  `rating` int(11) NOT NULL,
  -- hotel_id：外键 → hotels.hotel_id，必填，被评价的酒店；普通索引 idx_review_hotel 加速按酒店查评价。
  `hotel_id` bigint(20) NOT NULL,
  -- user_id：外键 → users.id，必填，评价人；普通索引（FKcgy...）加速按用户查评价。
  `user_id` bigint(20) NOT NULL,
  -- 主键 review_id。
  PRIMARY KEY (`review_id`),
  -- 普通索引（user_id）：外键列索引，按用户查评价时加速。
  KEY `FKcgy7qjc1r99dp117y9en6lxye` (`user_id`),
  -- 普通索引 idx_review_hotel（hotel_id）：酒店详情页查某酒店评价列表时加速。
  KEY `idx_review_hotel` (`hotel_id`),
  -- 外键：hotel_id 必须在 hotels.hotel_id 中存在；有评价的酒店不能直接删除。
  CONSTRAINT `FKb9igk5exfb4knqklcvka6cdhx` FOREIGN KEY (`hotel_id`) REFERENCES `hotels` (`hotel_id`),
  -- 外键：user_id 必须在 users.id 中存在；有评价的用户不能直接删除。
  CONSTRAINT `FKcgy7qjc1r99dp117y9en6lxye` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=3 表示导出时下一个评价 id 是 3（seed 写入 id 1~2）。
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 room_amenities：房间-设施关联表（多对多连接表）】一行表示「某间房配有某种设施」，例如 (room_id=2, amenity_id=2) 表示 201 房有 Infinity Pool Access。
-- 为什么需要它：一间房可以有多项设施，一项设施（如 WiFi）也被多间房共享，这是典型多对多，必须用中间表拆成两个一对多。
-- 主键是联合主键 (room_id, amenity_id)：同一间房同一设施只能出现一次，天然防重复，因此不需要额外的自增 id 列。
-- 外键 room_id → rooms.room_id、amenity_id → amenities.amenity_id：不能给不存在的房间或不存在的设施打标签。
-- 谁在读写：RoomDao.attachAmenities 用 SELECT ra.room_id, a.amenity_name FROM room_amenities ra JOIN amenities a ... 批量查设施名；RoomDao.setAmenities 更新房间设施时先 DELETE 旧关联再 INSERT IGNORE 新关联；删除房间前也要先删这里。
-- seed 共 136 行：每间房（1~20）都配了 amenity 1/3/4/8（高速 WiFi、空调、智能电视、健身房，共 80 行）；另有 14 间房配了 2/5/6/7（泳池、迷你吧、代客泊车、私家花园，共 56 行）；
-- amenity 9 Minibar、10 WiFi、11 Bathtub 在 seed 中没有被任何房间引用，属于字典里存在但暂未使用的条目（其中 WiFi 与 1 号 High-Speed WiFi 语义重复，是历史数据）。
CREATE TABLE IF NOT EXISTS `room_amenities` (
  -- room_id：外键 → rooms.room_id，联合主键第 1 列；表示哪间房。
  `room_id` bigint(20) NOT NULL,
  -- amenity_id：外键 → amenities.amenity_id，联合主键第 2 列；表示哪种设施；普通索引（FKm1qu...）加速「按设施查有哪些房」。
  `amenity_id` bigint(20) NOT NULL,
  -- 联合主键（room_id, amenity_id）：两列组合唯一，防止同一房间重复关联同一设施；查询某房间设施时按最左列 room_id 定位。
  PRIMARY KEY (`room_id`,`amenity_id`),
  -- 普通索引（amenity_id）：外键列需要索引；也用于按设施反查房间。
  KEY `FKm1qu088g1b1ufhd2mae8fhhmb` (`amenity_id`),
  -- 外键：amenity_id 必须在 amenities.amenity_id 中存在；被房间引用的设施不能直接删除。
  CONSTRAINT `FKm1qu088g1b1ufhd2mae8fhhmb` FOREIGN KEY (`amenity_id`) REFERENCES `amenities` (`amenity_id`),
  -- 外键：room_id 必须在 rooms.room_id 中存在；RoomDao 删除房间前会先 DELETE 这里，否则会被外键拦住。
  CONSTRAINT `FKps6ofup9gxhn8juqvproxbaud` FOREIGN KEY (`room_id`) REFERENCES `rooms` (`room_id`)
-- InnoDB / utf8mb4 / utf8mb4_unicode_ci；连接表不需要自增 id，所以没有 AUTO_INCREMENT。
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 room_categories：房型分类字典表】定义全局房型名称与说明，如 Standard Room（标准房）、Deluxe Room（豪华房）、Executive Suite（行政套房）、Presidential Suite（总统套房）。
-- 注意它是「全局字典」而不是「某家酒店的房型」：表里没有 hotel_id；一家酒店有哪些房型，由 rooms 表里该酒店房间的 category_id 决定
-- （例如酒店 1 同时有标准房、豪华房、行政套房、总统顶层套房；酒店 6 有标准房、豪华房、行政套房）。
-- 与 rooms 是 1:N：rooms.category_id 外键指向这里；页面房型卡片显示 room_categories.category_name，按房型筛选/统计也靠它。
-- 为什么单独建表：房型名称和描述在多间房、多家酒店间复用，避免每间房重复存一段描述；唯一索引保证房型名不重复。
-- seed 7 条：1 Standard Room、2 Deluxe Room、3 Family Suite、4 Executive Suite、5 Presidential Penthouse、6 Presidential Suite、7 Superior Suite（其中 3 号 Family Suite 暂无房间使用）。
CREATE TABLE IF NOT EXISTS `room_categories` (
  -- category_id：房型主键，自增；rooms.category_id 外键引用它。
  `category_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- category_name：房型英文名，varchar(50) 必填；唯一索引 UKcah... 保证房型名不重复；页面房型卡片直接显示它。
  `category_name` varchar(50) NOT NULL,
  -- description：房型说明，text 可空；例如 Standard Room 写 Classic comfort with modern touches, suitable for couples.。
  `description` text DEFAULT NULL,
  -- 主键 category_id。
  PRIMARY KEY (`category_id`),
  -- 唯一索引 UKcah...（category_name）：不允许出现两个同名房型。
  UNIQUE KEY `UKcah2uqwl69xtm51bmqblp6o9l` (`category_name`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=8 表示导出时下一个房型 id 是 8（seed 写入 id 1~7）。
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 rooms：房间表】一行是一间可以预订的实体房间（不是房型）：有房号、楼层、面积、最多住几人、每晚价格、所属酒店和所属房型。
-- 外键：hotel_id → hotels.hotel_id（属于哪家酒店）、category_id → room_categories.category_id（属于哪种房型）。
-- 唯一索引 UKs0ru...（hotel_id, room_number）：同一家酒店内房号不能重复，但不同酒店可以都叫 101（seed 里酒店 1 和酒店 2 都有 101，酒店 2/3/4 都有 303）。
-- room_status 枚举（4 选 1、必填）：AVAILABLE 可订、BOOKED 已预订（已付款且今天在住宿期内）、OCCUPIED 已入住（有 CHECKED_IN 订单）、MAINTENANCE 维修中（管理员人工设置，优先级最高，任何订单/支付操作都不会覆盖它）。
-- 重要：这一列存的是「存储房态」，页面显示时 RoomDao.ROOM_STATUS_COLUMN 会按今天和 bookings 实时推导（维修 > 有 CHECKED_IN 订单 > 覆盖今天的 CONFIRMED 订单 > 可订）；
-- RoomStatusService.refresh 在下单支付、改状态、取消退款时按同一套规则把推导结果写回这一列。所以 seed 里只有房间 1 是 OCCUPIED（因为订单 7 是 CHECKED_IN），其余都是 AVAILABLE。
-- 注意 PENDING（待支付）订单不会让房间变成 BOOKED；能否在某个日期区间预订，以 bookings 表的日期重叠判断为准，不只看这一列。
-- 业务入口：酒店详情页房型列表（RoomDao.findByHotelId）、/book 预订页按 roomId 查房间（RoomDao.findById）、管理员后台房间增删改（/api/rooms）、前台改房态（PUT /api/rooms/{id}/status）。
CREATE TABLE IF NOT EXISTS `rooms` (
  -- room_id：房间主键，自增；bookings.room_id、room_amenities.room_id 引用它。
  `room_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- capacity：最多入住人数，int 必填；下单时 guest_count 不能超过它（例如房间 1 容量 2，最多填 2 人）。
  `capacity` int(11) NOT NULL,
  -- floor_number：楼层，int 必填；页面显示 Floor X / X 层，例如 PH-1 在 5 层。
  `floor_number` int(11) NOT NULL,
  -- image：房间图片地址，varchar(255) 可空；seed 里既有 Unsplash 外链，也有 /rooms/room-201.jpg 这类本地静态图。
  `image` varchar(255) DEFAULT NULL,
  -- price_per_night：每晚房价 decimal(10,2) 必填；订单总价 = 它 × 住宿晚数；seed 范围 280.00~1300.00 元（酒店 2 的总统套房 303 房最贵 1300.00）。
  `price_per_night` decimal(10,2) NOT NULL,
  -- room_number：房号，varchar(20) 必填；同一酒店内唯一（见联合唯一索引），如 101、PH-1、W-102、SIG-201。
  `room_number` varchar(20) NOT NULL,
  -- room_size：房间面积，int 必填；页面按平方英尺显示（detail.sqft 模板 {size} sq ft），seed 范围 360~1500。
  `room_size` int(11) NOT NULL,
  -- room_status：存储房态枚举 AVAILABLE/BOOKED/MAINTENANCE/OCCUPIED，必填；页面展示会用实时推导值覆盖它，维修标记是唯一不会被自动改写的状态。
  `room_status` enum('AVAILABLE','BOOKED','MAINTENANCE','OCCUPIED') NOT NULL,
  -- category_id：外键 → room_categories.category_id，必填，房间所属房型；普通索引（FKs3ya...）加速按房型查房间。
  `category_id` bigint(20) NOT NULL,
  -- hotel_id：外键 → hotels.hotel_id，必填，房间所属酒店；联合唯一索引 (hotel_id, room_number) 的第一列，也是按酒店查房的主要条件。
  `hotel_id` bigint(20) NOT NULL,
  -- 主键 room_id。
  PRIMARY KEY (`room_id`),
  -- 联合唯一索引 UKs0ru...（hotel_id, room_number）：同一家酒店内房号不能重复，不同酒店可以重复（酒店 1、2 都有 101）；最左列 hotel_id 也用于按酒店查房。
  UNIQUE KEY `UKs0ruwew8std2kwbqqwg96ooeb` (`hotel_id`,`room_number`),
  -- 普通索引（category_id）：外键列索引，按房型筛选房间时加速。
  KEY `FKs3ya1bmk1lymqudi59qf826vl` (`category_id`),
  -- 外键：hotel_id 必须在 hotels.hotel_id 中存在；有房间的酒店不能直接删除。
  CONSTRAINT `FKp5lufxy0ghq53ugm93hdc941k` FOREIGN KEY (`hotel_id`) REFERENCES `hotels` (`hotel_id`),
  -- 外键：category_id 必须在 room_categories.category_id 中存在；被房间使用的房型不能直接删除。
  CONSTRAINT `FKs3ya1bmk1lymqudi59qf826vl` FOREIGN KEY (`category_id`) REFERENCES `room_categories` (`category_id`)
-- InnoDB / utf8mb4 / utf8mb4_unicode_ci；AUTO_INCREMENT=21 表示导出时下一个房间 id 是 21（seed 写入 id 1~20）。
) ENGINE=InnoDB AUTO_INCREMENT=21 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 staff：酒店员工人事表】记录员工的岗位、薪资和所属酒店；它与 users 是「同一批人的两份记录」：
-- users 存登录账号（邮箱、密码哈希、users.role='STAFF'），staff 存人事档案（staff.role 岗位、salary、assigned_hotel），两边靠 email 对应。
-- StaffService.createStaff 在同一事务里同时插入 staff 和 users 两行（同邮箱）；NotificationDao 用 staff JOIN users ON u.email = s.email 找员工登录账号；
-- BookingService.findStaffByEmail 按登录邮箱查 staff，判断岗位是否含 receptionist 以及 assigned_hotel，前台只能看自己酒店的订单。
-- 注意两个 role 不是一回事：staff.role 是岗位名称（varchar(50)，seed 里是 Receptionist 前台接待员 / Housekeeper 客房清洁员），
-- users.role 才是系统权限角色（ADMIN/CUSTOMER/STAFF）。岗位是 Housekeeper 的员工也能登录，但进不了前台办理入住/退房面板。
-- 外键 assigned_hotel → hotels.hotel_id：员工归属哪家酒店；seed 每家酒店 2 名 Receptionist + 1 名 Housekeeper（staff_id 1~24），
-- 另加 staff_id=25 的 staff@luxury.com（Vimalarajan Rajini，Receptionist，归属酒店 1），对应 users.id=2 的演示员工账号。
-- email 有唯一索引：一个邮箱只能有一条员工档案；工资 salary 是 decimal(10,2)，seed 范围 1050.00~3500.00。
CREATE TABLE IF NOT EXISTS `staff` (
  -- staff_id：员工档案主键，自增；/api/staff/{id} 用它定位。
  `staff_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- email：员工工作邮箱，varchar(100) 必填且有唯一索引；与 users.email 对应（同邮箱即同一个人的登录账号），也是前台查档案的匹配键。
  `email` varchar(100) NOT NULL,
  -- first_name：名，varchar(50) 必填；如 Lydia。
  `first_name` varchar(50) NOT NULL,
  -- last_name：姓，varchar(50) 必填；如 Sterling。
  `last_name` varchar(50) NOT NULL,
  -- role：岗位名称，varchar(50) 必填，自由文本；seed 为 Receptionist / Housekeeper；BookingService 判断是否包含 receptionist（忽略大小写）来决定能否进前台工作台。
  `role` varchar(50) NOT NULL,
  -- salary：月薪 decimal(10,2) 必填；后台员工表格展示，如 Receptionist 2130.00、Housekeeper 1130.00。
  `salary` decimal(10,2) NOT NULL,
  -- assigned_hotel：外键 → hotels.hotel_id，必填，员工所属酒店；前台只能查看/办理这家酒店的订单，站内通知也只发给该酒店员工。
  `assigned_hotel` bigint(20) NOT NULL,
  -- 主键 staff_id。
  PRIMARY KEY (`staff_id`),
  -- 唯一索引 UKpv...（email）：一个邮箱只能有一条员工档案。
  UNIQUE KEY `UKpvctx4dbua9qh4p4s3gm3scrh` (`email`),
  -- 普通索引（assigned_hotel）：外键列索引，按酒店查员工列表时加速。
  KEY `FK7vpes8r0fx28jcc7igfdn1pic` (`assigned_hotel`),
  -- 外键：assigned_hotel 必须在 hotels.hotel_id 中存在；有员工的酒店不能直接删除。
  CONSTRAINT `FK7vpes8r0fx28jcc7igfdn1pic` FOREIGN KEY (`assigned_hotel`) REFERENCES `hotels` (`hotel_id`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=26 表示导出时下一个员工 id 是 26（seed 写入 id 1~25）。
) ENGINE=InnoDB AUTO_INCREMENT=26 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
-- 【表 users：用户账号表】所有能登录系统的人都在这里：管理员（ADMIN）、普通顾客（CUSTOMER）、员工（STAFF）。
-- 主键叫 id（不是 user_id）；bookings.user_id、favorites.user_id、reviews.user_id、notifications.user_id 都引用 users.id。
-- 唯一索引 UK6dot...（email）：登录用邮箱，邮箱全局不能重复；登录时 UserDao.findByEmail 按邮箱查一行，再用 BCrypt.checkpw 比对密码哈希。
-- role 枚举：ADMIN 管理员（后台管理酒店/房间/员工/优惠/订单/支付退款）、CUSTOMER 顾客（预订、支付、评价、收藏）、STAFF 员工（前台办理入住/退房，范围受 staff.assigned_hotel 限制）。
-- status 枚举：ACTIVE 正常（可登录）、INACTIVE 已停用（密码正确也返回 403 Account is inactive）；seed 里 30 个账号全是 ACTIVE。
-- password 存的是 BCrypt 加盐哈希（约 60 个字符，$2a$10$ 开头），不是明文；同一个密码每次哈希结果不同，登录时用 BCrypt.checkpw 验证。本注释不抄录任何哈希或明文凭据。
-- seed 账号构成（共 30 行，id 1~30）：
-- id 1 admin@luxury.com 管理员（Akshaya Sanchith）；id 2 staff@luxury.com 员工演示账号（同时有 staff 表第 25 行档案，归属酒店 1）；
-- id 3 customer@luxury.com（Khaviya Harislan）与 id 4 jasmitha@example.com 为演示顾客；id 5~28 是 24 个度假村员工账号，邮箱与 staff 表 1~24 行一一对应；
-- id 29 chenruiden@gmail.com、id 30 3204559698@qq.com 是注册的顾客「梓豪 张」（同名同电话、不同邮箱，说明唯一约束只在 email 上，phone 可重复）；订单 8~11 属于用户 30。
-- 外键提醒：users 被 bookings/favorites/reviews/notifications 引用，有这些记录时不能直接删用户（默认 RESTRICT）；seed 中没有任何 INACTIVE 用户。
CREATE TABLE IF NOT EXISTS `users` (
  -- id：用户主键，自增；其他表的 user_id 外键都指向它。
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- created_at：注册时间（datetime(6)），可空；seed 里员工账号按 id 顺序集中在 2026-12-06 03:03:45~49 创建。
  `created_at` datetime(6) DEFAULT NULL,
  -- email：登录邮箱，varchar(100) 必填；唯一索引 UK6dot... 保证不重复（大小写不敏感排序规则下 Admin@x 与 admin@x 视为重复）。
  `email` varchar(100) NOT NULL,
  -- first_name：名，varchar(50) 必填；页面显示全名时与 last_name 拼接（如 梓豪 张）。
  `first_name` varchar(50) NOT NULL,
  -- last_name：姓，varchar(50) 必填；通知文案里的 Customer 梓豪 张 就来自这里。
  `last_name` varchar(50) NOT NULL,
  -- password：密码的 BCrypt 哈希，varchar(255) 必填；绝不存明文，也不在日志/响应里返回（AuthResponse 不带它）。
  `password` varchar(255) NOT NULL,
  -- phone：手机号，varchar(20) 可空；不做唯一约束，seed 中用户 29、30 填了同一个号码。
  `phone` varchar(20) DEFAULT NULL,
  -- profile_image：头像地址，varchar(255) 可空；seed 里前 4 个账号用 Unsplash 外链，员工账号为 NULL；上传头像时 ProfileImageServlet 只把 URL 写回这里。
  `profile_image` varchar(255) DEFAULT NULL,
  -- role：系统权限角色枚举 ADMIN/CUSTOMER/STAFF，必填；决定能访问哪些接口/页面，STAFF 还要结合 staff 表判断岗位和所属酒店。
  `role` enum('ADMIN','CUSTOMER','STAFF') NOT NULL,
  -- status：账号状态枚举 ACTIVE/INACTIVE，必填；登录时 AuthServlet 校验 ACTIVE，INACTIVE 返回 403。
  `status` enum('ACTIVE','INACTIVE') NOT NULL,
  -- updated_at：最近更新时间（datetime(6)），可空；改资料时 UserDao.updateProfile 写当前时间（用户 3 的 updated_at 2026-12-09 就晚于 created_at）。
  `updated_at` datetime(6) DEFAULT NULL,
  -- 主键 id。
  PRIMARY KEY (`id`),
  -- 唯一索引 UK6dot...（email）：邮箱全局唯一，是登录和注册查重的依据；并发注册同时通过查重时，由这个唯一索引拦住后插入的那条。
  UNIQUE KEY `UK6dotkott2kjsp8vw4d0m25fb7` (`email`)
-- InnoDB / utf8mb4；AUTO_INCREMENT=31 表示导出时下一个用户 id 是 31（seed 写入 id 1~30）。
) ENGINE=InnoDB AUTO_INCREMENT=31 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
-- 【脚本收尾】以下 6 行把开头保存的会话设置恢复原值：时区、SQL_MODE、外键检查、唯一检查、MariaDB 注释提示级别。
-- 它们和开头的 SET 成对出现，保证脚本即使被手工用 mysql 客户端执行，也不会把当前会话留在「不检查外键」的危险状态。
-- SchemaInitializer 会把这些 /*! 开头的行丢掉，由它自己在执行前后分别 SET FOREIGN_KEY_CHECKS=0 / 1 达到同样效果。
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*M!100616 SET NOTE_VERBOSITY=@OLD_NOTE_VERBOSITY */;


