-- =============================================================
-- 澜庭酒店 LANTING HOTEL — 酒店客房预订管理系统
-- 数据库初始化脚本（建表 + 初始数据）
-- 适用环境：MySQL 8.0+ / MariaDB 10.5+
-- 导入方式：mysql -u root -p < luxury_resort_db.sql
-- 导入后数据库：luxury_resort_db（字符集 utf8mb4）
-- =============================================================

-- 导入准备：SET NAMES utf8mb4 让当前连接按 UTF-8 解析脚本里的中文（如「未名颂」「梓豪 张」）；如果客户端字符集不对，中文酒店名和地址会变成问号或乱码。
-- 下一行 SET FOREIGN_KEY_CHECKS = 0 只对当前连接、本次导入会话生效，临时关闭外键约束检查，原因见下方说明（数据按表名字母序导出，子表 INSERT 会排在父表之前）。
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;
-- 从这里到文件末尾的 SET FOREIGN_KEY_CHECKS = 1 之间，外键约束不再检查：建表、删表、插入都按脚本书写顺序执行，适合整库重建。
-- 注意这是会话级设置，不影响其他连接；如果导入中途异常退出，应重新打开连接或确认没有带着「关闭外键」的状态继续做业务操作。

-- 建库语句：如果 luxury_resort_db 不存在就创建，已存在不报错（IF NOT EXISTS）；字符集 utf8mb4、排序规则 utf8mb4_unicode_ci，保证中文能正确存取，按城市名比较时也不区分大小写。
-- 下一行 USE 把后续所有建表、插入都作用到这个库上，所以脚本里的表名都不用再写数据库前缀。
CREATE DATABASE IF NOT EXISTS `luxury_resort_db` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE `luxury_resort_db`;
-- 【文件导读】这是「澜庭酒店 LANTING HOTEL 酒店客房预订管理系统」的数据库完整导出文件（建表 + 演示数据 + 外键约束），库名 luxury_resort_db，字符集 utf8mb4（能存中文），存储引擎 InnoDB（支持事务和外键）。
-- 它是什么：一份 mysqldump 风格的整库脚本，前半段是 13 条 CREATE TABLE 建表语句（含主键、唯一索引、普通索引、外键），后半段是 436 条 INSERT 初始数据；既用于第一次建库，也用于答辩演示时一键恢复一套能登录、能下单、能支付的完整数据。
-- 和运行时脚本的关系：主站（backend-jsp）启动时 SchemaInitializer 读的是 classpath 里的 schema.sql 与 seed.sql（位于 backend-jsp/src/main/resources），并不是直接读本文件；本文件是同一套结构和数据的完整导出版，方便用 MySQL 客户端手工建库、做备份或给老师看全貌。三处表结构应保持一致，改结构时要同步修改。
-- 怎么使用：方式一，在项目目录执行命令行 mysql -u root -p < database/luxury_resort_db.sql（或先登录 mysql 再执行 SOURCE database/luxury_resort_db.sql）；方式二，用 Navicat / MySQL Workbench 等客户端「运行 SQL 文件」导入。
-- 导入前注意：脚本会先 DROP TABLE 再重建 13 张表，然后灌入演示数据，所以对已有的同名库执行会清空原有数据；正式数据不要直接在这个库上跑。
-- 执行顺序：① SET NAMES utf8mb4 告诉 MySQL 后续内容按 UTF-8 解析；② SET FOREIGN_KEY_CHECKS = 0 临时关闭外键检查；③ CREATE DATABASE IF NOT EXISTS 建库并 USE 切换；④ 按字母序 DROP 13 张旧表；⑤ 按字母序 CREATE 13 张新表；⑥ 按字母序 INSERT 初始数据；⑦ 最后 SET FOREIGN_KEY_CHECKS = 1 恢复外键检查。
-- 包含哪些表（13 张）：
-- 1) hotels 酒店；2) room_categories 房型分类；3) rooms 具体房间；4) amenities 设施字典；5) room_amenities 房间-设施多对多中间表；
-- 6) users 系统账号（管理员/员工/顾客）；7) staff 员工人事信息；8) bookings 订单；9) payments 支付记录；10) promotions 优惠活动；
-- 11) reviews 酒店评价；12) favorites 用户收藏酒店；13) notifications 站内通知。
-- 表间关系概览（谁引用谁）：
-- · hotels 1 对多 rooms（rooms.hotel_id）、1 对多 staff（staff.assigned_hotel）、1 对多 reviews（reviews.hotel_id）、1 对多 favorites（favorites.hotel_id）。
-- · room_categories 1 对多 rooms（rooms.category_id）：分类只是「房型名」，真正被预订的是 rooms 里的具体房间。
-- · rooms 与 amenities 是多对多：靠中间表 room_amenities（联合主键 room_id + amenity_id）把「某房间有某设施」拆成一行行记录。
-- · users 1 对多 bookings（bookings.user_id）、1 对多 favorites、1 对多 reviews、1 对多 notifications。
-- · rooms 1 对多 bookings（bookings.room_id）：一笔订单订的是一间具体房间，不是房型。
-- · bookings 与 payments 是 1 对 1：payments.booking_id 上有唯一索引，一笔订单最多一条支付记录；付款成功或退款体现在 payments.payment_status。
-- · favorites 上 (user_id, hotel_id) 联合唯一：同一用户对同一家酒店最多收藏一次。
-- · promotions 是独立表，没有外键；staff 与 users 只靠 email 对应，没有外键（弱关联）；notifications 只有 user_id 外键，订单号只写在 message 文本里。
-- 为什么脚本要关闭外键检查：数据是按表名字母序导出的，bookings、payments 等带外键的表排在 hotels、rooms、users 之前；如果开着外键检查，插入 bookings 时引用的房间和用户还没写进去，会直接报外键错误。关闭后由脚本保证数据本身对得上，最后再恢复检查。
-- 数据规模速览（本文件真实行数）：hotels 8、room_categories 7、rooms 20、amenities 11、room_amenities 136、users 30、staff 25、bookings 11、payments 11、promotions 2、reviews 2、notifications 173、favorites 0（建表语句写了 AUTO_INCREMENT=4，但没有任何 INSERT）。
-- 阅读建议：先看每张 CREATE TABLE 上方的说明了解字段和约束，再跳到后半段看每张表第一行 INSERT 前的数据说明；答辩时老师最常问的是「外键有什么作用」「为什么订单和支付是一对一」「为什么房间和设施要多对多中间表」。
-- 老师可能追问：既然有外键，为什么 Java 里还要再校验一遍？→ 外键只保证「引用的行存在」；像房间是否维修、日期是否冲突、金额是否一致、同一用户是否重复收藏这些业务规则数据库约束表达不了，必须在 Service 里判断。
-- 老师可能追问：这个脚本能重复执行吗？→ 能，因为先 DROP TABLE IF EXISTS 再 CREATE TABLE IF NOT EXISTS，每次导入都是一套全新的演示数据；代价是已有数据会被清空。

-- 删表阶段：把 13 张表按表名字母序全部 DROP（IF EXISTS 表示表不存在也不报错）。
-- 为什么必须先关外键再删：表之间有外键引用，不关检查时删父表（如 users、hotels）可能被外键挡住；关掉后可以任意顺序清理，保证脚本能重复导入。
-- 再次提醒：这一段会删除同名库里这 13 张表的全部数据，导入前确认没有需要保留的内容。
DROP TABLE IF EXISTS `amenities`;
DROP TABLE IF EXISTS `bookings`;
DROP TABLE IF EXISTS `favorites`;
DROP TABLE IF EXISTS `hotels`;
DROP TABLE IF EXISTS `notifications`;
DROP TABLE IF EXISTS `payments`;
DROP TABLE IF EXISTS `promotions`;
DROP TABLE IF EXISTS `reviews`;
DROP TABLE IF EXISTS `room_amenities`;
DROP TABLE IF EXISTS `room_categories`;
DROP TABLE IF EXISTS `rooms`;
DROP TABLE IF EXISTS `staff`;
DROP TABLE IF EXISTS `users`;

-- 【amenities 房间设施字典表】每条记录是一种设施（WiFi、泳池、健身房等），本身不挂酒店也不挂房间，通过中间表 room_amenities 与 rooms 形成多对多关系。
-- 主键：amenity_id（bigint 自增）；唯一索引 UKbe8trq6t1oqf3pggbj934s9kj 建在 amenity_name 上，保证设施名不重复登记。
-- 字段：amenity_id 设施编号；amenity_name（varchar(50) NOT NULL）设施英文名，页面按中英词典翻译成中文显示，所以库里只存一份英文。
-- 表间关联：被 room_amenities.amenity_id 外键引用；删除某设施前要先删掉中间表里的关联行。
-- 业务数据例子：初始 11 条，id 1~11；其中 1 High-Speed WiFi、3 Climate Control A/C、4 Smart LED TV、8 24/7 Fitness Center 关联全部 20 个房间，2、5、6、7 各关联 14 个房间，9 Minibar、10 WiFi、11 Bathtub 在演示数据里没有房间使用。
-- 老师可能追问：为什么设施名要唯一索引？→ 防止出现两条 WiFi 导致页面标签重复、房间关联混乱，也保证按名称查询时结果唯一。
-- 老师可能追问：9、10、11 号设施为什么没用上？→ 它们是历史种子数据留下的（10 WiFi 与 1 High-Speed WiFi、9 Minibar 与 5 Gourmet Mini Bar、11 Bathtub 语义重复），不影响功能，如实说明即可。
CREATE TABLE IF NOT EXISTS `amenities` (
  `amenity_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `amenity_name` varchar(50) NOT NULL,
  PRIMARY KEY (`amenity_id`),
  UNIQUE KEY `UKbe8trq6t1oqf3pggbj934s9kj` (`amenity_name`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【bookings 订单表】系统的核心业务表：一行就是一笔预订，表示「某个用户（user_id）预订某间具体房间（room_id）在 check_in_date 到 check_out_date 之间入住」。
-- 主键：booking_id（bigint 自增）。外键：user_id → users.id（下单人）；room_id → rooms.room_id（被订的具体房间，不是房型）。
-- 索引：KEY FKeyog2oic85xg7hsu2je2lx3s6(user_id) 是 user_id 外键自动带的索引，查「我的订单」用；idx_booking_room_dates(room_id, check_in_date, check_out_date) 用于判断某房间在日期区间内有没有冲突订单；idx_booking_status(booking_status) 用于按状态筛选和统计。
-- 字段：booking_id 订单号；booking_date（datetime(6)）下单时间；booking_status 订单状态枚举；check_in_date 入住日；check_out_date 离店日；guest_count（int）入住人数；total_amount（decimal(10,2)）订单总金额；room_id、user_id 两个外键。
-- 枚举 booking_status 的 5 个取值：PENDING 待支付、CONFIRMED 已确认（支付成功）、CHECKED_IN 已入住、COMPLETED 已完成（已退房）、CANCELLED 已取消。
-- 状态机：PENDING → CONFIRMED 或 CANCELLED；CONFIRMED → CHECKED_IN 或 CANCELLED；CHECKED_IN → COMPLETED；CANCELLED 和 COMPLETED 是终点，不能再改。
-- 日期规则是「左闭右开」：入住日算住宿、离店日不算。例如 12-06 入住、12-09 离店住 12-06、12-07、12-08 三晚，12-09 当天房间可以卖给下一位客人。会占房、阻止同期重复预订的状态是 PENDING、CONFIRMED、CHECKED_IN。
-- 业务数据例子：booking_id=1，用户 3 订房间 2（340 元/晚），2026-10-06 至 10-09 共 3 晚，total_amount=1020.00，状态 COMPLETED；booking_id=7，用户 3 订房间 1（300 元/晚），12-06 至 12-13 共 7 晚，total_amount=2100.00，状态 CHECKED_IN。
-- 删除策略：外键没有写 ON DELETE CASCADE，默认是 RESTRICT——删掉还有订单的用户或房间会被数据库拒绝，必须先处理订单。
-- 老师可能追问：为什么没有「同一房间同一日期只能一条订单」的唯一约束？→ 日期区间冲突用唯一索引表达不了，防重复预订靠应用层：BookingService 在事务里先锁房间行，再查 check_in_date < 新离店日 AND check_out_date > 新入住日 且状态为占房状态的订单。
CREATE TABLE IF NOT EXISTS `bookings` (
  `booking_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `booking_date` datetime(6) DEFAULT NULL,
  -- booking_status：订单状态，MySQL 枚举只允许这 5 个值；导出时按字母序排列（CANCELLED、CHECKED_IN、COMPLETED、CONFIRMED、PENDING），书写顺序不影响取值。
  `booking_status` enum('CANCELLED','CHECKED_IN','COMPLETED','CONFIRMED','PENDING') NOT NULL,
  -- check_in_date：入住日期，date 类型只存年月日不含时分秒；入住当天算住宿。
  `check_in_date` date NOT NULL,
  -- check_out_date：离店日期；离店当天不算住宿，12-06 入住、12-09 离店住 3 晚（12-06、12-07、12-08）。
  `check_out_date` date NOT NULL,
  -- guest_count：入住人数，下单时 BookingService 会校验它不超过对应房间的 rooms.capacity。
  `guest_count` int(11) NOT NULL,
  -- total_amount：订单总金额，decimal(10,2) 精确到分；算法 = 住宿晚数 × 房间 price_per_night，使用优惠码时再乘 (1 - 折扣百分比 / 100)，以数据库里的房价为准，防止前端改价。
  `total_amount` decimal(10,2) NOT NULL,
  -- room_id：外键指向 rooms.room_id，表示被预订的那一间具体客房（如房间 2 是未名颂的 201），不是房型分类编号。
  `room_id` bigint(20) NOT NULL,
  -- user_id：外键指向 users.id，表示下单的顾客；room_id 与 user_id 都是 NOT NULL，一笔订单必须同时有下单人和房间。
  `user_id` bigint(20) NOT NULL,
  PRIMARY KEY (`booking_id`),
  KEY `FKeyog2oic85xg7hsu2je2lx3s6` (`user_id`),
  KEY `idx_booking_room_dates` (`room_id`,`check_in_date`,`check_out_date`),
  KEY `idx_booking_status` (`booking_status`),
  CONSTRAINT `FKeyog2oic85xg7hsu2je2lx3s6` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKrgoycol97o21kpjodw1qox4nc` FOREIGN KEY (`room_id`) REFERENCES `rooms` (`room_id`)
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【favorites 用户收藏酒店表】用户的心愿单：一行表示「某用户收藏了某家酒店」。酒店详情页点收藏 → 插入一行；取消收藏 → 按 hotel_id 和当前用户删除这一行。
-- 主键：favorite_id（bigint 自增）。唯一约束 uk_favorites_user_hotel(user_id, hotel_id)：同一用户对同一家酒店最多一条记录，重复收藏会被数据库拒绝（Service 里也会先查再插）。
-- 索引与外键：KEY FKqa4ycc3qde1un6g79ycq24766(hotel_id) 给 hotel_id 外键用；user_id → users.id、hotel_id → hotels.hotel_id 两个外键保证收藏的人和酒店都真实存在。
-- 字段：favorite_id 收藏编号；created_at（datetime(6)）收藏时间，列表按它倒序把最近收藏排前面；hotel_id 被收藏的酒店；user_id 收藏人。
-- 业务数据例子：这个文件里没有任何 favorites 的 INSERT，但建表语句写着 AUTO_INCREMENT=4，说明导出前曾存在过 3 条收藏、导出时已清空，所以新导入的演示库初始收藏为空。
-- 老师可能追问：为什么唯一约束是 (user_id, hotel_id) 两个列而不是只约束 hotel_id？→ 要限制的是「同一用户不能重复收藏同一家酒店」，不同用户当然可以各自收藏同一家酒店，所以必须是两列联合唯一。
CREATE TABLE IF NOT EXISTS `favorites` (
  `favorite_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `hotel_id` bigint(20) NOT NULL,
  `user_id` bigint(20) NOT NULL,
  PRIMARY KEY (`favorite_id`),
  UNIQUE KEY `uk_favorites_user_hotel` (`user_id`,`hotel_id`),
  KEY `FKqa4ycc3qde1un6g79ycq24766` (`hotel_id`),
  CONSTRAINT `FKk7du8b8ewipawnnpg76d55fus` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKqa4ycc3qde1un6g79ycq24766` FOREIGN KEY (`hotel_id`) REFERENCES `hotels` (`hotel_id`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【hotels 酒店表】一家酒店一行。演示数据有 8 家澜庭酒店：浦东新区未名颂、南山区序光、武昌区屿间、历下区里巷志、市南区集物所、东城区禾光里、海珠区栖刻、上城区舍予。
-- 主键：hotel_id（bigint 自增）。普通索引 idx_hotel_city(city)、idx_hotel_country(country) 是为按城市/地区筛选预留的；当前 HotelDao.search 用 LOWER(h.city) LIKE 做包含匹配，列被函数包住时索引用不上，不过酒店数量少，影响不大。
-- 字段（英文列在前、中文列成对）：hotel_id 酒店编号；hotel_name / hotel_name_zh 英文名 / 中文名（varchar(100)）；address / address_zh 英文 / 中文地址（varchar(255)）；city / city_zh 城市（varchar(100)）；country / country_zh 国家或地区（varchar(100)）；contact_number 联系电话；email 酒店邮箱；description / description_zh 英文 / 中文简介（text 长文本）；image 封面图路径（varchar(255)）；star_rating 评分（double）；created_at 创建时间（datetime(6)）。
-- 注意 country 列：真实数据里存的其实是「区」（Pudong New Area、Nanshan District 等），城市在 city 列（Shanghai、Shenzhen 等）；这是原项目字段命名的遗留。首页的目的地搜索在 Java 里把 city、country、city_zh、country_zh 和词典翻译后的城市/地区共 6 个文本一起做忽略大小写的包含匹配，REST 搜索则查 city、country、hotel_name 三列。
-- 中英双列设计：英文列 NOT NULL，中文列（*_zh）允许 NULL，属于可选的补充字段，缺中文时不会报错；HotelDao 一次把两套都查出来，页面按当前语言选择显示哪一套。
-- star_rating 的真实含义：它是带一位小数的评分（种子值 4.7~4.9），不是整数星级；种子值是直接写死的展示分，只有通过系统新增或删除评价时，ReviewService 才按该酒店全部评价的平均分四舍五入到一位小数写回这里。
-- 表间关联：1 家酒店对多个 rooms（rooms.hotel_id）、多个 staff（staff.assigned_hotel）、多条 reviews（reviews.hotel_id）、多条 favorites（favorites.hotel_id）。
-- 业务数据例子：hotel_id=1 未名颂（上海浦东，4.9 分）下面有 4 间房（101、201、301、PH-1）；hotel_id=6 禾光里（北京东城）有 3 间房（SIG-101、SIG-201、SIG-301）。
-- 老师可能追问：为什么评分用 double 而不是 int？→ 页面要显示 4.9、4.8 这样的一位小数，整数存不下；Java 端 HotelDTO.starRating 用包装类型 Double，空值表示还没评分。
CREATE TABLE IF NOT EXISTS `hotels` (
  `hotel_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `address` varchar(255) NOT NULL,
  `city` varchar(100) NOT NULL,
  `contact_number` varchar(20) DEFAULT NULL,
  `country` varchar(100) NOT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `description` text DEFAULT NULL,
  `email` varchar(100) DEFAULT NULL,
  `hotel_name` varchar(100) NOT NULL,
  `image` varchar(255) DEFAULT NULL,
  -- star_rating：酒店评分/星级（double，可为空），种子值 4.7~4.9；新增或删除评价时 ReviewService 会把该酒店所有评价的平均分四舍五入到一位小数后写回这一列。
  `star_rating` double DEFAULT NULL,
  `address_zh` varchar(255) DEFAULT NULL,
  `city_zh` varchar(100) DEFAULT NULL,
  `country_zh` varchar(100) DEFAULT NULL,
  `description_zh` text DEFAULT NULL,
  `hotel_name_zh` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`hotel_id`),
  KEY `idx_hotel_city` (`city`),
  KEY `idx_hotel_country` (`country`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【notifications 站内通知表】页面右上角铃铛里的消息：下单成功、支付成功、退款、订单状态变化时由 Service 自动写入，用户只能看到和标记自己的通知。
-- 主键：notification_id（bigint 自增）。外键：user_id → users.id（接收人）；KEY FK9y21adhxn0ayjhfocscqox7bh(user_id) 是该外键自动带的索引，按接收人查通知。
-- 字段：notification_id 通知编号；user_id 接收人；title（varchar(100)）标题，用固定英文文案；message（text）正文，包含客人姓名、订单号、酒店名、金额等；read_status（bit(1)）是否已读；created_at（datetime(6)）生成时间。
-- 标题取值（来自数据）：New Booking Created（新订单，发给管理员和酒店员工）、Booking Payment Confirmed（支付成功，发给顾客）、Booking Refund Processed（退款，发给顾客）、Booking Status Updated（订单状态变更，发给顾客）、Booking Status Changed（订单状态变更，发给管理员和员工）、Refund Processed（退款处理，发给顾客）。
-- read_status 用 bit(1) 只占 1 位：1 已读、0 未读；Java 里用 ResultSet.getBoolean 读成 true/false，标记已读执行 UPDATE notifications SET read_status = 1 WHERE notification_id = ?。
-- 注意没有 booking_id 外键：订单号只写在 message 文本里，所以通知不会因为订单被删而受外键约束（这也是通知里能出现 bookings 表里没有的 #12~#17 号订单的原因）。
-- 业务数据例子：173 条通知，notification_id 从 2 到 187 不连续（缺号是导出前被删掉的行）；接收人规律是管理员 user_id=1、对应酒店的员工账号、以及下单顾客 user_id=3 或 30。
-- 老师可能追问：通知为什么不做成外键关联订单？→ 通知是给用户看的文本消息，需要保留历史；只要求接收人存在（user_id 外键），订单信息写在正文里更灵活。
CREATE TABLE IF NOT EXISTS `notifications` (
  `notification_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `message` text NOT NULL,
  -- read_status：是否已读，bit(1) 只存一位，0 未读、1 已读；导出文件里 0 写成 '\0'，1 写成控制字符（编辑器里可能看起来是空白）。
  `read_status` bit(1) NOT NULL,
  `title` varchar(100) NOT NULL,
  `user_id` bigint(20) NOT NULL,
  PRIMARY KEY (`notification_id`),
  KEY `FK9y21adhxn0ayjhfocscqox7bh` (`user_id`),
  CONSTRAINT `FK9y21adhxn0ayjhfocscqox7bh` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=106 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【payments 支付记录表】记录一笔订单的支付或退款结果，与 bookings 是一对一：一笔订单最多一条支付记录。
-- 主键：payment_id（bigint 自增）。唯一约束 UKnuscjm6x127hkb15kcb8n56wo(booking_id) 保证一单只付一次（1 对 1）；UKlryndveuwa4k5qthti0pkmtlx(transaction_id) 保证交易流水号不重复。
-- 外键：booking_id → bookings.booking_id；付款记录不能脱离订单存在。
-- 字段：payment_id 支付编号；booking_id 所属订单；amount（decimal(10,2)）支付金额；payment_method（varchar(50)）支付方式；payment_status 支付状态枚举；transaction_id（varchar(100)）交易流水号；payment_date（datetime(6)）支付时间。
-- 枚举 payment_status 的 4 个取值：COMPLETED 支付成功、FAILED 支付失败、PENDING 待处理、REFUNDED 已退款；只有 COMPLETED 计入后台营收统计（SUM(amount) WHERE payment_status = 'COMPLETED'）。
-- 状态变化：支付成功写 COMPLETED 并把订单从 PENDING 改成 CONFIRMED；订单取消时，已支付的记录改成 REFUNDED，仍待支付的记录改成 FAILED，没有支付记录就跳过。
-- 业务数据例子：11 条记录与订单 1~11 一一对应；payment_id=1 对应 booking 1，金额 1020.00，方式 FriMi，状态 COMPLETED；payment_id=4 对应 booking 4，金额 2450.00，方式 Bank Transfer，状态 REFUNDED。
-- 这是模拟支付，没有接真实银行或第三方网关；payment_method 里 FriMi、Dialog ezCash、mCash 是原斯里兰卡项目留下的钱包名称，Alipay、WeChat Pay、Bank Transfer 是后来加的。
-- 老师可能追问：为什么 booking_id 既有外键又有唯一索引？→ 外键保证订单存在，唯一索引保证一笔订单只有一条支付记录（1 对 1）；重复支付会在插入时触发唯一冲突，业务层也会先查是否已有支付。
CREATE TABLE IF NOT EXISTS `payments` (
  `payment_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- amount：支付金额，decimal(10,2)；必须等于对应订单的 bookings.total_amount，PaymentService 会拿数据库里的订单金额核对，前端传入不一致会被拒绝。
  `amount` decimal(10,2) NOT NULL,
  `payment_date` datetime(6) DEFAULT NULL,
  `payment_method` varchar(50) NOT NULL,
  -- payment_status：支付状态枚举，COMPLETED 成功、FAILED 失败、PENDING 待处理、REFUNDED 已退款；营收统计只累加 COMPLETED。
  `payment_status` enum('COMPLETED','FAILED','PENDING','REFUNDED') NOT NULL,
  `transaction_id` varchar(100) DEFAULT NULL,
  -- booking_id：外键指向 bookings.booking_id；配合上面的唯一索引，保证一笔订单只能有一条支付记录。
  `booking_id` bigint(20) NOT NULL,
  PRIMARY KEY (`payment_id`),
  UNIQUE KEY `UKnuscjm6x127hkb15kcb8n56wo` (`booking_id`),
  UNIQUE KEY `UKlryndveuwa4k5qthti0pkmtlx` (`transaction_id`),
  CONSTRAINT `FKc52o2b1jkxttngufqp3t7jr3h` FOREIGN KEY (`booking_id`) REFERENCES `bookings` (`booking_id`)
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【promotions 优惠活动表】管理优惠码：促销码就是活动标题 title（如 WELCOME10、LUXURY25），顾客在预订向导第 3 步输入，系统忽略大小写匹配，校验通过后按折扣百分比减免总价。
-- 主键：promotion_id（bigint 自增）。没有外键，是独立字典表；title 没有唯一约束（Service 也不校验重名，直接调接口可以插入两条同名活动，verify 用 LIMIT 1 只会命中其中一条）。
-- 字段：promotion_id 活动编号；title（varchar(100)）活动标题兼促销码；discount_percentage（decimal(5,2)）折扣百分比；start_date 开始日期；end_date 结束日期；status（varchar(20)）活动状态。
-- discount_percentage 的含义：10.00 表示减免 10%（金额 × 0.90），25.00 表示减免 25%（金额 × 0.75）；用 decimal(5,2) 精确存百分比，不用 float 以免金额计算出现误差。
-- status 为什么是 varchar 而不是 enum：数据库里通常存 ACTIVE，但管理页展示时 PromotionService 会按今天日期临时推导 UPCOMING（未开始）/ EXPIRED（已结束），这个展示状态不回写数据库；只有 verify 校验发现过期时才把状态写回 EXPIRED。
-- 业务数据例子：2 条活动，都是 ACTIVE——promotion_id=1 WELCOME10 减免 10%（2026-11-06 ~ 2027-06-06）；promotion_id=2 LUXURY25 减免 25%（2026-12-01 ~ 2027-01-05）。
-- 需要如实说明的限制：GET /api/promotions/verify/{code} 校验时会检查状态和起止日期；但下单时 BookingService 只按标题查 status 为 ACTIVE 的活动，不再看日期，所以「状态还是 ACTIVE 但已过期」的活动在下单时仍会打折。
-- 老师可能追问：为什么日期区间要存两个 date 列而不是一个字符串？→ date 类型能直接做大小比较和校验，也方便管理页按日期推导展示状态。
CREATE TABLE IF NOT EXISTS `promotions` (
  `promotion_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- discount_percentage：折扣百分比，decimal(5,2) 两位小数；10.00 表示减免 10%（金额 × 0.90），25.00 表示减免 25%（金额 × 0.75）。
  `discount_percentage` decimal(5,2) NOT NULL,
  `end_date` date NOT NULL,
  `start_date` date NOT NULL,
  `status` varchar(20) NOT NULL,
  `title` varchar(100) NOT NULL,
  PRIMARY KEY (`promotion_id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【reviews 酒店评价表】顾客住完后给酒店打分和留言；酒店详情页按酒店展示评价列表，提交或删除评价后 ReviewService 会重算该酒店的平均分并写回 hotels.star_rating。
-- 主键：review_id（bigint 自增）。普通索引 idx_review_hotel(hotel_id) 用于按酒店查评价；KEY FKcgy7qjc1r99dp117y9en6lxye(user_id) 是 user_id 外键自动带的索引。
-- 外键：hotel_id → hotels.hotel_id（被评酒店）、user_id → users.id（评价人）；两列都 NOT NULL。
-- 字段：review_id 评价编号；hotel_id 被评酒店；user_id 评价人；rating（int）评分；comment（text，可空）评价内容；created_date（datetime(6)）评价时间。
-- rating 没有 CHECK 约束，1~5 的合法范围靠 ReviewService 在写入前校验；comment 可以为空（只打分不写字）。
-- 评价资格：不是想评就能评——ReviewService 会查 bookings JOIN rooms，要求该用户在这家酒店存在 booking_status = COMPLETED 的订单；但表本身没有唯一约束，同一用户对同一酒店理论上可以写多条。
-- 业务数据例子：2 条评价——review_id=1 由用户 3 给酒店 1 打 5 分；review_id=2 由用户 4 给酒店 3 打 4 分；评论内容都是英文原文，页面直接展示不翻译。
-- 老师可能追问：为什么种子酒店的 star_rating 是 4.9，而 reviews 里酒店 1 只有一条 5 分评价？→ 种子评分是直接写死的展示分；只有通过系统新增或删除评价时才会按 reviews 的平均分重算并覆盖，所以初始数据两者并不相等。
CREATE TABLE IF NOT EXISTS `reviews` (
  `review_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `comment` text DEFAULT NULL,
  `created_date` datetime(6) DEFAULT NULL,
  -- rating：评分，1~5 的整数（页面用星星展示）；数据库没有 CHECK 约束，合法范围由 ReviewService 校验。
  `rating` int(11) NOT NULL,
  `hotel_id` bigint(20) NOT NULL,
  `user_id` bigint(20) NOT NULL,
  PRIMARY KEY (`review_id`),
  KEY `FKcgy7qjc1r99dp117y9en6lxye` (`user_id`),
  KEY `idx_review_hotel` (`hotel_id`),
  CONSTRAINT `FKb9igk5exfb4knqklcvka6cdhx` FOREIGN KEY (`hotel_id`) REFERENCES `hotels` (`hotel_id`),
  CONSTRAINT `FKcgy7qjc1r99dp117y9en6lxye` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【room_amenities 房间-设施中间表】把 rooms 与 amenities 的多对多关系拆成两列：一行 = 某间房拥有某种设施。一个房间可以有多个设施，一种设施也可以出现在多个房间。
-- 主键：联合主键 (room_id, amenity_id)，既保证同一个房间不会重复挂同一设施，也天然是这两列的联合索引；这张表没有自增列。
-- 外键：room_id → rooms.room_id；amenity_id → amenities.amenity_id。KEY FKm1qu088g1b1ufhd2mae8fhhmb(amenity_id) 给 amenity_id 外键用（联合主键最左列是 room_id，按 amenity_id 查需要单独索引）。
-- 字段：room_id（bigint）房间编号；amenity_id（bigint）设施编号；没有其他业务字段。
-- 业务数据例子：136 行关联，只用到 1~8 号设施；1、3、4、8 号设施关联全部 20 个房间（各 20 行），2、5、6、7 号设施各关联 14 个房间（各 14 行），合计 80 + 56 = 136 行；9、10、11 号设施没有关联行。
-- 查询怎么用：RoomDao 先查 rooms，再用 room_amenities JOIN amenities 批量取出每个房间的设施名称集合，页面用循环渲染成设施标签，避免每个房间单独查一次。
-- 老师可能追问：为什么不在 rooms 表里加一列 amenities 存「WiFi,TV,泳池」字符串？→ 那样违反第一范式，难以按设施筛选、统计和修改；中间表是标准的多对多实现，删除房间或设施时外键也会阻止留下悬空关联。
CREATE TABLE IF NOT EXISTS `room_amenities` (
  `room_id` bigint(20) NOT NULL,
  `amenity_id` bigint(20) NOT NULL,
  PRIMARY KEY (`room_id`,`amenity_id`),
  KEY `FKm1qu088g1b1ufhd2mae8fhhmb` (`amenity_id`),
  CONSTRAINT `FKm1qu088g1b1ufhd2mae8fhhmb` FOREIGN KEY (`amenity_id`) REFERENCES `amenities` (`amenity_id`),
  CONSTRAINT `FKps6ofup9gxhn8juqvproxbaud` FOREIGN KEY (`room_id`) REFERENCES `rooms` (`room_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【room_categories 房型分类表】房型字典：标准房、豪华房、家庭套房、行政套房、总统顶层套房、总统套房、高级套房。它描述的是「房型名称」，不是具体房间；一个分类可以对应多家酒店的多个房间。
-- 主键：category_id（bigint 自增）；唯一索引 UKcah2uqwl69xtm51bmqblp6o9l(category_name) 防止出现两个同名房型。
-- 字段：category_id 分类编号；category_name（varchar(50) NOT NULL）分类英文名，页面按中英词典翻译成中文；description（text，可空）分类介绍。
-- 表间关联：被 rooms.category_id 外键引用；某个分类下还有房间时不能直接删掉它。
-- 业务数据例子：7 条，id 1~7——1 Standard Room、2 Deluxe Room、3 Family Suite、4 Executive Suite、5 Presidential Penthouse、6 Presidential Suite、7 Superior Suite；其中 5、6、7 只被三间高端房使用（room 4 用 5、room 17 用 6、room 19 用 7）。
-- 老师可能追问：房型和房间为什么要拆两张表？→ 房型名称和介绍会被很多房间共用，拆开避免重复存储；订单和房态都落到具体房间上，房型只负责分类展示。
CREATE TABLE IF NOT EXISTS `room_categories` (
  `category_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `category_name` varchar(50) NOT NULL,
  `description` text DEFAULT NULL,
  PRIMARY KEY (`category_id`),
  UNIQUE KEY `UKcah2uqwl69xtm51bmqblp6o9l` (`category_name`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【rooms 具体房间表】一行是一间可以单独预订的客房（有唯一房号），不是房型。价格、容量、面积、楼层、图片、房态都记在这里。
-- 主键：room_id（bigint 自增）。唯一约束 UKs0ruwew8std2kwbqqwg96ooeb(hotel_id, room_number)：同一家酒店内房号不能重复，但不同酒店可以重复（hotel 1 的 room 1 和 hotel 2 的 room 5 都叫 101；hotel 2、3、4 的 room 17、18、19 都叫 303）。
-- 外键：hotel_id → hotels.hotel_id（所属酒店）；category_id → room_categories.category_id（房型分类）；KEY FKs3ya1bmk1lymqudi59qf826vl(category_id) 给 category_id 外键用。
-- 字段：room_id 房间编号；hotel_id 所属酒店；category_id 房型分类；room_number（varchar(20)）房号；floor_number（int）楼层；capacity（int）可住人数；price_per_night（decimal(10,2)）每晚房价；room_size（int）房间面积数值；image（varchar(255)）房间图片地址；room_status 房态枚举。
-- 枚举 room_status 的 4 个取值：AVAILABLE 可预订、BOOKED 已预订、MAINTENANCE 维修中、OCCUPIED 已占用。
-- 重要：room_status 是存储的房态（人工维修标记也存这里），但页面展示时 RoomDao 会用 CASE 表达式结合 bookings 实时推导：维修优先 → 有 CHECKED_IN 订单则 OCCUPIED → 有覆盖今天的 CONFIRMED 订单则 BOOKED → 否则 AVAILABLE；所以不能只看这一列就断定房间今天能不能订。
-- 业务数据例子：20 间房 room_id 1~20，覆盖 8 家酒店——hotel 1 有 4 间（room 1~4）；hotel 2 有 3 间（5、6、17）；hotel 3 有 2 间（7、18）；hotel 4 有 2 间（8、19）；hotel 5 有 2 间（9、20）；hotel 6 有 3 间（10~12）；hotel 7 有 2 间（13、14）；hotel 8 有 2 间（15、16）。价格 280.00~1300.00，容量 2~4 人，楼层 1~5，面积数值 360~1500。
-- 房态数据：只有 room 1（未名颂 101）是 OCCUPIED，对应 booking 7 已入住；其余 19 间都是 AVAILABLE；没有 BOOKED 或 MAINTENANCE 的种子房间，方便演示时自己下单或改维修。
-- 表间关联：被 bookings.room_id 与 room_amenities.room_id 引用；image 列一部分是 Unsplash 外链，一部分是本地路径（/rooms/room-201.jpg、/hotels/jiwusuo-w102.jpg 等）。
-- 老师可能追问：为什么订单不直接订房型？→ 每间房有独立房号和房态，预订必须落到具体房间才能判断日期冲突和更新房态；房型只用于分类和展示。
CREATE TABLE IF NOT EXISTS `rooms` (
  `room_id` bigint(20) NOT NULL AUTO_INCREMENT,
  -- capacity：可住人数上限（int）；下单时 guest_count 不能超过它，超过会报人数超过房间容量的业务错误。
  `capacity` int(11) NOT NULL,
  `floor_number` int(11) NOT NULL,
  `image` varchar(255) DEFAULT NULL,
  -- price_per_night：每晚房价，decimal(10,2) 精确到分；总价 = 晚数 × 这个价格（再按优惠码打折），以数据库价格为准防止前端改价。
  `price_per_night` decimal(10,2) NOT NULL,
  -- room_number：房号（如 101、303、PH-1、SIG-201、W-102）；与 hotel_id 一起组成唯一约束，同一家酒店内不能重号。
  `room_number` varchar(20) NOT NULL,
  `room_size` int(11) NOT NULL,
  -- room_status：存储的房态枚举，AVAILABLE 可订、BOOKED 已预订、MAINTENANCE 维修中、OCCUPIED 已占用；查询展示时还会结合 bookings 实时推导，维修标记优先级最高。
  `room_status` enum('AVAILABLE','BOOKED','MAINTENANCE','OCCUPIED') NOT NULL,
  `category_id` bigint(20) NOT NULL,
  `hotel_id` bigint(20) NOT NULL,
  PRIMARY KEY (`room_id`),
  UNIQUE KEY `UKs0ruwew8std2kwbqqwg96ooeb` (`hotel_id`,`room_number`),
  KEY `FKs3ya1bmk1lymqudi59qf826vl` (`category_id`),
  CONSTRAINT `FKp5lufxy0ghq53ugm93hdc941k` FOREIGN KEY (`hotel_id`) REFERENCES `hotels` (`hotel_id`),
  CONSTRAINT `FKs3ya1bmk1lymqudi59qf826vl` FOREIGN KEY (`category_id`) REFERENCES `room_categories` (`category_id`)
) ENGINE=InnoDB AUTO_INCREMENT=21 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【staff 员工人事表】记录酒店员工的姓名、邮箱、岗位、薪资和所属酒店。它不存密码，也不能用来登录；员工登录账号在 users 表（同邮箱、role=STAFF），两张表靠 email 对应，没有外键。
-- 主键：staff_id（bigint 自增）。唯一索引 UKpvctx4dbua9qh4p4s3gm3scrh(email) 保证员工邮箱不重复；外键 assigned_hotel → hotels.hotel_id；KEY FK7vpes8r0fx28jcc7igfdn1pic(assigned_hotel) 是该外键自动带的索引。
-- 字段：staff_id 员工编号；email（varchar(100)）邮箱；first_name / last_name（varchar(50)）名 / 姓；role（varchar(50)）岗位，数据里有 Receptionist 前台和 Housekeeper 保洁；salary（decimal(10,2)）薪资；assigned_hotel（bigint）所属酒店编号。
-- 业务数据例子：25 名员工 staff_id 1~25；酒店 1~8 各 3 人（2 名前台 + 1 名保洁），按酒店顺序编号：酒店 1 是 1~3、酒店 2 是 4~6、……、酒店 8 是 22~24；第 25 条是 staff@luxury.com（Vimalarajan Rajini，前台，酒店 1），也就是演示员工账号对应的人事记录。薪资范围 1050.00~3500.00。
-- 和 users 的对应关系：staff 1~24 的邮箱分别对应 users 5~28 的员工登录账号；staff 25 对应 users 2（staff@luxury.com）。StaffService 新增员工时会在同一事务里同时插入 staff 和 users 两行；删除时按 email 先删 users 再删 staff。
-- 通知怎么用到它：下单或订单状态变化时，系统按 assigned_hotel 找到该酒店的员工，再按邮箱找到 users 账号写通知，所以 notifications 里酒店 1 的员工接收人是 user 5、6、7。
-- 老师可能追问：为什么员工表不直接加 user_id 外键？→ 当前设计是两表靠 email 弱关联（没有外键），因为原项目先有 staff 表、后有统一的 users 登录表；代价是删除或改邮箱时要靠 Service 同步两表，答辩时如实说明即可。
CREATE TABLE IF NOT EXISTS `staff` (
  `staff_id` bigint(20) NOT NULL AUTO_INCREMENT,
  `email` varchar(100) NOT NULL,
  `first_name` varchar(50) NOT NULL,
  `last_name` varchar(50) NOT NULL,
  `role` varchar(50) NOT NULL,
  -- salary：薪资，decimal(10,2) 精确到分；只用于后台员工管理表格的展示和增删改，不参与订单或支付计算。
  `salary` decimal(10,2) NOT NULL,
  -- assigned_hotel：外键指向 hotels.hotel_id，表示这名员工归属哪家酒店；系统按它决定把该酒店的新订单通知发给哪些员工账号。
  `assigned_hotel` bigint(20) NOT NULL,
  PRIMARY KEY (`staff_id`),
  UNIQUE KEY `UKpvctx4dbua9qh4p4s3gm3scrh` (`email`),
  KEY `FK7vpes8r0fx28jcc7igfdn1pic` (`assigned_hotel`),
  CONSTRAINT `FK7vpes8r0fx28jcc7igfdn1pic` FOREIGN KEY (`assigned_hotel`) REFERENCES `hotels` (`hotel_id`)
) ENGINE=InnoDB AUTO_INCREMENT=26 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 【users 系统账号表】登录、注册、个人资料、角色权限都以这张表为准；三种角色：ADMIN 管理员、STAFF 员工、CUSTOMER 顾客。
-- 主键：id（bigint 自增，注意列名是 id 而不是 user_id）；唯一索引 UK6dotkott2kjsp8vw4d0m25fb7(email) 保证邮箱不重复，登录和找用户都按邮箱查（所以邮箱上不能有两条相同记录）。
-- 字段：id 账号编号；email（varchar(100)）邮箱；password（varchar(255)）密码的 BCrypt 哈希；first_name / last_name（varchar(50)）名 / 姓；phone（varchar(20)，可空）手机号；profile_image（varchar(255)，可空）头像地址；role 角色枚举；status 账号状态枚举；created_at 注册时间；updated_at 最后修改时间（改资料时更新）。
-- 枚举 role：ADMIN 管理员（后台全部权限）、CUSTOMER 顾客（预订、支付、评价、收藏）、STAFF 员工（所属酒店的前台/房态管理）。枚举 status：ACTIVE 正常、INACTIVE 停用（停用账号不能登录，种子数据全部是 ACTIVE）。
-- 密码安全：password 存的是初始密码的 BCrypt 哈希（$2a$ 开头、60 字符的不可逆哈希），数据库里没有明文；登录时用 BCrypt 比对，注册或改密码时先生成哈希再存。这里不抄录任何哈希或明文。
-- 业务数据例子：30 个账号 id 1~30。id 1 admin@luxury.com 管理员；id 2 staff@luxury.com 员工；id 3 customer@luxury.com 顾客 Khaviya Harislan（演示主账号，订单 1、3~7）；id 4 jasmitha@example.com 顾客（订单 2）；id 5~28 是 24 个 @resorts.com 员工账号；id 29、30 是两位同名「梓豪 张」的顾客账号（29 没下过单，30 下了订单 8~11）。
-- 被哪些表引用：bookings.user_id、favorites.user_id、reviews.user_id、notifications.user_id 都是外键指向 users.id，所以不能随意删除有业务记录的账号。
-- 老师可能追问：为什么不在数据库里存明文密码？→ 数据库被拖库时明文会直接泄露；BCrypt 是加盐的单向哈希，同一个密码每次生成的哈希都不同，登录时只能「比对」不能「解密」，这是行业标准做法。
CREATE TABLE IF NOT EXISTS `users` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `email` varchar(100) NOT NULL,
  `first_name` varchar(50) NOT NULL,
  `last_name` varchar(50) NOT NULL,
  -- password：登录密码的 BCrypt 哈希（$2a$ 开头、60 字符的不可逆哈希），数据库里没有明文；登录时用 BCrypt 比对，注册或改密码时先生成哈希再存。
  `password` varchar(255) NOT NULL,
  `phone` varchar(20) DEFAULT NULL,
  `profile_image` varchar(255) DEFAULT NULL,
  -- role：账号角色枚举，ADMIN 管理员、CUSTOMER 顾客、STAFF 员工；接口层按它判断有没有权限做某件事。
  `role` enum('ADMIN','CUSTOMER','STAFF') NOT NULL,
  -- status：账号状态枚举，ACTIVE 正常、INACTIVE 停用；停用账号不能登录（当前种子数据全部是 ACTIVE）。
  `status` enum('ACTIVE','INACTIVE') NOT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK6dotkott2kjsp8vw4d0m25fb7` (`email`)
) ENGINE=InnoDB AUTO_INCREMENT=31 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 【数据部分导读】下面 436 条 INSERT 是开发时从运行中的演示库导出的数据（时间戳集中在 2026-12-06 ~ 2026-12-09），按表名字母序排列：amenities、bookings、hotels、notifications、payments、promotions、reviews、room_amenities、room_categories、rooms、staff、users。
-- 写法特点：每条 INSERT 都是独立的一行完整语句（没有跨行元组、没有一条语句插多行），并且显式写出主键 id；因此可以在各表第一行 INSERT 前插入注释而不会破坏语句。
-- 外键引用顺序：虽然前面 SET FOREIGN_KEY_CHECKS = 0 让 INSERT 不受父表顺序限制，但逻辑上的引用关系仍然对得上——amenities ← room_amenities → rooms → hotels / room_categories；users → bookings → payments；users / hotels → reviews；users / hotels → favorites；users → notifications。
-- 自增 ID 说明：显式写入主键后，MySQL 会把各表的 AUTO_INCREMENT 推到「已写入的最大 id + 1」，之后业务新增记录从那里继续；建表语句里写的 AUTO_INCREMENT 只是导出瞬间的快照。
-- favorites 表在这个文件里没有任何 INSERT，所以导入后初始收藏为空；其余 12 张表都有数据。
-- -----------------------------
-- 初始数据（演示账号 / 酒店 / 房型 / 订单等）
-- -----------------------------

-- 【amenities 数据】11 条设施，id 1~11；插入顺序不是按 id 升序（8、11、3、5、1……），而是按设施名字母序导出，因为 amenity_id 显式指定，插入顺序不影响最终结果。
-- 编号与名称对照：1 High-Speed WiFi、2 Infinity Pool Access、3 Climate Control A/C、4 Smart LED TV、5 Gourmet Mini Bar、6 Valet Parking、7 Private Garden Access、8 24/7 Fitness Center、9 Minibar、10 WiFi、11 Bathtub；其中 9、10、11 没有房间关联。
-- 老师可能追问：显式插入 id 后自增会不会乱？→ 不会，MySQL 会把自增计数器推到当前最大 id 之后，后续不传 id 的 INSERT 继续往后分配，不会和已有 id 冲突。
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (8,'24/7 Fitness Center');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (11,'Bathtub');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (3,'Climate Control A/C');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (5,'Gourmet Mini Bar');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (1,'High-Speed WiFi');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (2,'Infinity Pool Access');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (9,'Minibar');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (7,'Private Garden Access');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (4,'Smart LED TV');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (6,'Valet Parking');
INSERT INTO `amenities` (`amenity_id`, `amenity_name`) VALUES (10,'WiFi');
-- 【bookings 数据】11 笔订单 booking_id 1~11，是演示库里发生过真实操作后留下的快照：2 笔 COMPLETED（#1、#2）、1 笔 CHECKED_IN（#7）、8 笔 CANCELLED（#3~#6、#8~#11）；没有 PENDING 或 CONFIRMED 的存量订单，这两种状态是运行中下单、支付时才会出现的。
-- 金额核对（总价 = 晚数 × 每晚房价）：#1 房间 2（340×3 晚，10-06→10-09）= 1020.00；#2 房间 7（330×4）= 1320.00；#3 房间 3（360×5）= 1800.00；#4、#5 房间 5、6（350×7）= 2450.00；#6、#7 房间 1（300×7）= 2100.00；#8 房间 2（340×14）= 4760.00；#9 房间 9（350×13）= 4550.00；#10 房间 5（350×12）= 4200.00；#11 房间 5（350×17）= 5950.00。
-- 下单人对应：#1、#3~#7 属于顾客 3（customer@luxury.com）；#2 属于顾客 4（jasmitha@example.com）；#8~#11 属于顾客 30（梓豪 张）。
-- 房间对应：#1、#8 订房间 2；#2 订房间 7；#3 订房间 3；#4、#10、#11 订房间 5；#5 订房间 6；#6、#7 订房间 1；#9 订房间 9；这些房间编号都能在后面的 rooms 数据里找到。
-- 日期与状态细节：#1 的入住日 2026-10-06 早于下单时间 2026-12-06，说明这条是历史数据直接写库生成的；#7 状态 CHECKED_IN、房间 1 的 room_status=OCCUPIED 与它对应。
-- 外键顺序：#1~#11 的 user_id（3、4、30）在后面的 users 数据里，room_id（1、2、3、5、6、7、9）在后面的 rooms 数据里；因为导入了 FOREIGN_KEY_CHECKS=0，bookings 写在 rooms、users 之前也不会报错，但逻辑上仍然对得上。
-- 老师可能追问：为什么订单没有「同一房间同一天只能一条」的唯一约束？→ 日期区间冲突用唯一索引表达不了，防重复预订靠应用层：BookingService 在事务里先锁房间行，再查 check_in_date < 新离店日 AND check_out_date > 新入住日 且状态为 PENDING/CONFIRMED/CHECKED_IN 的重叠订单。
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (1,'2026-12-06 03:03:49.849236','COMPLETED','2026-10-06','2026-10-09',2,1020.00,2,3);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (2,'2026-12-06 03:03:49.871907','COMPLETED','2026-11-06','2026-11-10',2,1320.00,7,4);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (3,'2026-12-06 03:03:49.887140','CANCELLED','2026-12-11','2026-12-16',2,1800.00,3,3);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (4,'2026-12-06 07:56:40.549568','CANCELLED','2026-12-06','2026-12-13',1,2450.00,5,3);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (5,'2026-12-06 08:30:29.882580','CANCELLED','2026-12-06','2026-12-13',1,2450.00,6,3);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (6,'2026-12-06 08:42:39.457285','CANCELLED','2026-12-13','2026-12-20',1,2100.00,1,3);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (7,'2026-12-06 09:29:10.555109','CHECKED_IN','2026-12-06','2026-12-13',1,2100.00,1,3);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (8,'2026-12-07 06:52:35.544456','CANCELLED','2026-12-12','2026-12-26',1,4760.00,2,30);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (9,'2026-12-07 06:57:02.440372','CANCELLED','2026-12-11','2026-12-24',1,4550.00,9,30);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (10,'2026-12-07 06:57:44.298212','CANCELLED','2026-12-08','2026-12-20',1,4200.00,5,30);
INSERT INTO `bookings` (`booking_id`, `booking_date`, `booking_status`, `check_in_date`, `check_out_date`, `guest_count`, `total_amount`, `room_id`, `user_id`) VALUES (11,'2026-12-07 07:01:39.407902','CANCELLED','2026-12-09','2026-12-26',1,5950.00,5,30);
-- 【hotels 数据】8 家澜庭酒店 hotel_id 1~8，按编号顺序插入：1 浦东新区未名颂（上海）、2 南山区序光（深圳）、3 武昌区屿间（武汉）、4 历下区里巷志（济南）、5 市南区集物所（青岛）、6 东城区禾光里（北京）、7 海珠区栖刻（广州）、8 上城区舍予（杭州）。
-- 每行 16 个字段：英文名、地址、城市、区、电话、创建时间、英文简介、邮箱、封面图、评分，再加中文名、中文地址、中文城市、中文区、中文简介；created_at 全部是 2026-12-06 03:03:46，说明是同一批种子数据生成的。
-- 小细节：country 列存的其实是区（Pudong New Area、Nanshan District 等），城市在 city 列；邮箱域名统一是 lantinghotel.com，但前缀 dambulla、sigiriya、kandy、anuradhapura、nuwaraeliya 等沿用了原斯里兰卡度假村项目的地名。
-- 评分数据：hotel 1、6、8 是 4.9；hotel 2、4、7 是 4.8；hotel 3、5 是 4.7。封面图路径有 .jpg 也有 .png（如 hotel 5 的 /hotels/jiwusuo.png）。
-- 外键被引用：hotel 1~8 会被后面的 rooms.hotel_id、staff.assigned_hotel、reviews.hotel_id、favorites.hotel_id 引用，编号必须一一对应。
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (1,'No. 1 Century Avenue, Pudong New Area, Shanghai','Shanghai','+86 138 1688 3721','Pudong New Area','2026-12-06 03:03:46.043129','Combining the ease of home with the professionalism of a hotel, we create immersive living scenes through heartfelt expression, thoughtful design, unconventional details, and diverse mixed-use offerings, providing aspiring explorers with constant inspiration and richer possibilities.','dambulla@lantinghotel.com','Weimingsong Pudong','/hotels/weimingsong.jpg',4.9,'上海市浦东新区世纪大道1号','上海','浦东新区','融合了Home的轻松自在和Hotel的专业品质，通过忠于内心的表达、别有巧思的设计、打破常规的细节和多元复合的业态，打造浸润式的生活场景。为有志阶层探索精彩世界提供源源不断的灵感和更多丰富的可能性。','浦东新区未名颂');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (2,'No. 9037 Shennan Avenue, Nanshan District, Shenzhen','Shenzhen','+86 139 2688 5390','Nanshan District','2026-12-06 03:03:46.050693','Perfectly positioned with a distinctive artistic sensibility, we serve those who pursue a refined quality of life, gathering the quiet strength of inner calm.','ella@lantinghotel.com','Xuguang Nanshan','/hotels/xuguang.jpg',4.8,'深圳市南山区深南大道9037号','深圳','南山区','坐拥完美的地理优势，具有独特的艺术品位，专注服务于对生活品质有追求的人群，凝聚内心宁静的力量','南山区序光');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (3,'No. 1 Sheshan Xishanpo, Wuchang District, Wuhan','Wuhan','+86 137 8755 6412','Wuchang District','2026-12-06 03:03:46.060465','Departing from the water imagery of lan, Yu builds a more universal sense of separation and exclusivity; Jian replaces the subtlety of hidden with a direct statement of both physical and psychological distance. The name carries an innate sense of spatial coordinates, evoking a spiritual island away from daily life without further explanation, and meeting contemporary desires for micro-retreats and light escapes.','haputale@lantinghotel.com','Yujian Wuchang','/hotels/yujian.jpg',4.7,'武汉市武昌区蛇山西山坡特1号','武汉','武昌区','脱离“澜”的水意象，用“屿”构建更普世的隔离感与专属感；“间”替代“隐”的含蓄，直接点明“物理与心理的双重距离”。名字自带空间坐标感，无需额外解释即可让人联想到“远离日常的精神岛屿”，契合当代人对“微度假”“轻避世”的需求。','武昌区屿间');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (4,'No. 1 Baotuquan South Road, Lixia District, Jinan','Jinan','+86 136 8166 2048','Lixia District','2026-12-06 03:03:46.068016','Pop-up shops by local curators, open-air rooftop cinema, and city walking maps co-created by guests make this a living archive of youth culture.','kandy@lantinghotel.com','Lixiangzhi Lixia','/hotels/lixiangzhi.jpg',4.8,'济南市历下区趵突泉南路1号','济南','历下区','本地主理人快闪店、屋顶露天电影、住客共创的城市漫游地图，是青年文化的活态档案馆','历下区里巷志');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (5,'No. 8 Laiyang Road, Shinan District, Qingdao','Qingdao','+86 135 8577 3196','Shinan District','2026-12-06 03:03:46.077543','Test-sleep-ready emerging designer furniture, rotating monthly themed exhibitions, and a permanent wall displaying guest works create an ever-running showcase of life aesthetics.','anuradhapura@lantinghotel.com','Jiwusuo Shinan','/hotels/jiwusuo.png',4.7,'青岛市市南区莱阳路8号','青岛','市南区','可试睡的新锐设计师家具、每月更换的主题展览、住客作品永久陈列墙，是永不落幕的生活美学提案现场。','市南区集物所');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (6,'East Chang\'an Avenue, Dongcheng District, Beijing','Beijing','+86 138 6522 8847','Dongcheng District','2026-12-06 03:03:46.084935','A pick-your-own organic garden, parent-child craft workshops, and age-tiered nature exploration trails make this a growth community that nourishes family bonds.','sigiriya@lantinghotel.com','Heguangli Dongcheng','/hotels/heguangli.jpg',4.9,'北京市东城区东长安街','北京','东城区','可采摘的有机菜园、父母与孩子共创的手作工坊、按年龄分层的自然探索路线，是滋养亲子关系的成长社区。','东城区禾光里');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (7,'No. 222 Yuejiang West Road, Haizhu District, Guangzhou','Guangzhou','+86 139 3866 7521','Haizhu District','2026-12-06 03:03:46.092194','Modular spaces that adapt on demand, a community late-night canteen, and flexible leases with worry-free changes make this an instant anchor of belonging for urban nomads.','matale@lantinghotel.com','Qike Haizhu','/hotels/qike.jpg',4.8,'广州市海珠区阅江西路222号','广州','海珠区','可按需切换的模块化空间、社区共享的深夜食堂、灵活租期的无忧退改服务，是城市游牧者的“即时归属支点”','海珠区栖刻');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (8,'Block A, Civic Center, No. 18 Jiefang East Road, Shangcheng District, Hangzhou','Hangzhou','+86 137 8699 4230','Shangcheng District','2026-12-06 03:03:46.100698','Handwritten local living guides from the host, a no-menu home-style table, and take-home local souvenirs make this a spiritual haven against standardization.','nuwaraeliya@lantinghotel.com','Sheyu Shangcheng','/hotels/sheyu.jpg',4.9,'杭州市上城区解放东路18号市民中心A座','杭州','上城区','主理人手写的在地生活指南、无菜单的家常餐桌、可带走的在地风物伴手礼，是反标准化的精神栖息地。','上城区舍予');
-- 【notifications 数据】173 条站内通知，notification_id 从 2 到 187 不连续（缺 1、7、31 等，是对应行在导出前已被删除或未导出）。
-- 标题分布：Booking Status Changed 68 条、New Booking Created 64 条、Booking Status Updated 15 条、Booking Payment Confirmed 14 条、Booking Refund Processed 10 条、Refund Processed 2 条。
-- 接收人规律：user_id=1 是管理员；user_id=2 是 staff@luxury.com；下单顾客是 user_id=3 或 30；酒店员工按所属酒店收通知——酒店 1→5/6/7，酒店 2→8/9/10，酒店 3→11/12/13，酒店 4→14/15/16，酒店 5→17/18/19，酒店 6→20/21/22，酒店 7→23/24/25，酒店 8→26/27/28。
-- read_status 的写法：bit(1) 的 0 导出为 '\0'，1 导出为控制字符（在编辑器里可能看起来像空白，就是本行 message 后面那个小格子）；173 条里 21 条已读、152 条未读。
-- 历史遗留说明：通知文案里提到 booking #12~#17 以及 ¥612.00（680 打九折）、¥680.00 等金额，但 bookings 表只导出 1~11 号订单；因为 notifications 对 bookings 没有外键，这些历史通知不会导致导入失败。
-- 文案例子：'Your payment of ¥2450 for Room 101 at Xuguang Nanshan is successful.' 是顾客 3 为订单 #4 支付成功后收到的确认通知；'Customer Khaviya Harislan created booking ID #4 for Xuguang Nanshan.' 是下单时发给管理员和酒店员工的提醒。
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (2,'2026-12-06 07:56:40.692236','Customer Khaviya Harislan created booking ID #4 for Xuguang Nanshan.','','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (3,'2026-12-06 07:56:40.710453','Customer Khaviya Harislan created booking ID #4 for Xuguang Nanshan.','\0','New Booking Created',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (4,'2026-12-06 07:56:40.717386','Customer Khaviya Harislan created booking ID #4 for Xuguang Nanshan.','\0','New Booking Created',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (5,'2026-12-06 07:56:40.724491','Customer Khaviya Harislan created booking ID #4 for Xuguang Nanshan.','\0','New Booking Created',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (6,'2026-12-06 07:56:40.812123','Your payment of ¥2450 for Room 101 at Xuguang Nanshan is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (8,'2026-12-06 08:30:30.026655','Customer Khaviya Harislan created booking ID #5 for Xuguang Nanshan.','','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (9,'2026-12-06 08:30:30.043340','Customer Khaviya Harislan created booking ID #5 for Xuguang Nanshan.','\0','New Booking Created',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (10,'2026-12-06 08:30:30.049702','Customer Khaviya Harislan created booking ID #5 for Xuguang Nanshan.','\0','New Booking Created',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (11,'2026-12-06 08:30:30.055119','Customer Khaviya Harislan created booking ID #5 for Xuguang Nanshan.','\0','New Booking Created',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (12,'2026-12-06 08:30:30.130499','Your payment of ¥2450 for Room 205 at Xuguang Nanshan is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (13,'2026-12-06 08:30:44.515471','Your payment of ¥2450.00 for Room 205 has been successfully refunded to your original payment method.','\0','Booking Refund Processed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (14,'2026-12-06 08:30:44.521117','Your booking reservation status for Room 205 has been updated to CANCELLED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (15,'2026-12-06 08:30:44.526798','Booking ID #5 status updated to CANCELLED.','','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (16,'2026-12-06 08:30:44.536089','Booking ID #5 status updated to CANCELLED.','\0','Booking Status Changed',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (17,'2026-12-06 08:30:44.540972','Booking ID #5 status updated to CANCELLED.','\0','Booking Status Changed',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (18,'2026-12-06 08:30:44.545089','Booking ID #5 status updated to CANCELLED.','\0','Booking Status Changed',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (19,'2026-12-06 08:30:46.183356','Your payment of ¥2450.00 for Room 101 has been successfully refunded to your original payment method.','\0','Booking Refund Processed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (20,'2026-12-06 08:30:46.185955','Your booking reservation status for Room 101 has been updated to CANCELLED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (21,'2026-12-06 08:30:46.190542','Booking ID #4 status updated to CANCELLED.','','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (22,'2026-12-06 08:30:46.195942','Booking ID #4 status updated to CANCELLED.','\0','Booking Status Changed',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (23,'2026-12-06 08:30:46.200124','Booking ID #4 status updated to CANCELLED.','\0','Booking Status Changed',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (24,'2026-12-06 08:30:46.203659','Booking ID #4 status updated to CANCELLED.','\0','Booking Status Changed',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (25,'2026-12-06 08:30:48.353689','Your payment of ¥1800.00 for Room 301 has been successfully refunded to your original payment method.','\0','Booking Refund Processed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (26,'2026-12-06 08:30:48.355906','Your booking reservation status for Room 301 has been updated to CANCELLED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (27,'2026-12-06 08:30:48.359889','Booking ID #3 status updated to CANCELLED.','','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (28,'2026-12-06 08:30:48.365360','Booking ID #3 status updated to CANCELLED.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (29,'2026-12-06 08:30:48.368856','Booking ID #3 status updated to CANCELLED.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (30,'2026-12-06 08:30:48.372240','Booking ID #3 status updated to CANCELLED.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (32,'2026-12-06 08:42:39.466575','Customer Khaviya Harislan created booking ID #6 for Weimingsong Pudong.','','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (33,'2026-12-06 08:42:39.470640','Customer Khaviya Harislan created booking ID #6 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (34,'2026-12-06 08:42:39.474032','Customer Khaviya Harislan created booking ID #6 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (35,'2026-12-06 08:42:39.478162','Customer Khaviya Harislan created booking ID #6 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (36,'2026-12-06 08:42:39.505041','Your payment of ¥2100 for Room 101 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (37,'2026-12-06 08:42:47.775160','Your payment of ¥2100.00 for Room 101 has been successfully refunded to your original payment method.','\0','Booking Refund Processed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (38,'2026-12-06 08:42:47.779835','Your booking reservation status for Room 101 has been updated to CANCELLED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (39,'2026-12-06 08:42:47.784183','Booking ID #6 status updated to CANCELLED.','','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (40,'2026-12-06 08:42:47.790093','Booking ID #6 status updated to CANCELLED.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (41,'2026-12-06 08:42:47.794368','Booking ID #6 status updated to CANCELLED.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (42,'2026-12-06 08:42:47.799038','Booking ID #6 status updated to CANCELLED.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (44,'2026-12-06 09:29:10.562684','Customer Khaviya Harislan created booking ID #7 for Weimingsong Pudong.','','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (45,'2026-12-06 09:29:10.566496','Customer Khaviya Harislan created booking ID #7 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (46,'2026-12-06 09:29:10.568974','Customer Khaviya Harislan created booking ID #7 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (47,'2026-12-06 09:29:10.571023','Customer Khaviya Harislan created booking ID #7 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (48,'2026-12-06 09:29:10.574089','Customer Khaviya Harislan created booking ID #7 for Weimingsong Pudong.','','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (49,'2026-12-06 09:29:10.598609','Your payment of ¥2100 for Room 101 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (50,'2026-12-06 09:29:32.719797','Your booking reservation status for Room 101 has been updated to CHECKED_IN.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (51,'2026-12-06 09:29:32.723879','Booking ID #7 status updated to CHECKED_IN.','','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (52,'2026-12-06 09:29:32.731495','Booking ID #7 status updated to CHECKED_IN.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (53,'2026-12-06 09:29:32.734028','Booking ID #7 status updated to CHECKED_IN.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (54,'2026-12-06 09:29:32.738606','Booking ID #7 status updated to CHECKED_IN.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (55,'2026-12-06 09:29:32.743296','Booking ID #7 status updated to CHECKED_IN.','','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (57,'2026-12-07 06:52:35.574679','Customer 梓豪 张 created booking ID #8 for Weimingsong Pudong.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (58,'2026-12-07 06:52:35.588666','Customer 梓豪 张 created booking ID #8 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (59,'2026-12-07 06:52:35.595172','Customer 梓豪 张 created booking ID #8 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (60,'2026-12-07 06:52:35.603312','Customer 梓豪 张 created booking ID #8 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (61,'2026-12-07 06:52:35.611904','Customer 梓豪 张 created booking ID #8 for Weimingsong Pudong.','\0','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (62,'2026-12-07 06:52:35.690006','Your payment of ¥4760 for Room 201 at Weimingsong Pudong is successful.','','Booking Payment Confirmed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (64,'2026-12-07 06:57:02.449248','Customer 梓豪 张 created booking ID #9 for Jiwusuo Shinan.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (65,'2026-12-07 06:57:02.459829','Customer 梓豪 张 created booking ID #9 for Jiwusuo Shinan.','\0','New Booking Created',17);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (66,'2026-12-07 06:57:02.466326','Customer 梓豪 张 created booking ID #9 for Jiwusuo Shinan.','\0','New Booking Created',18);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (67,'2026-12-07 06:57:02.470352','Customer 梓豪 张 created booking ID #9 for Jiwusuo Shinan.','\0','New Booking Created',19);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (68,'2026-12-07 06:57:02.512002','Your payment of ¥4550 for Room W-102 at Jiwusuo Shinan is successful.','','Booking Payment Confirmed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (69,'2026-12-07 06:57:15.357064','Your payment of ¥4550.00 for Room W-102 has been successfully refunded to your original payment method.','','Booking Refund Processed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (70,'2026-12-07 06:57:15.361321','Your booking reservation status for Room W-102 has been updated to CANCELLED.','','Booking Status Updated',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (71,'2026-12-07 06:57:15.365994','Booking ID #9 status updated to CANCELLED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (72,'2026-12-07 06:57:15.380582','Booking ID #9 status updated to CANCELLED.','\0','Booking Status Changed',17);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (73,'2026-12-07 06:57:15.390134','Booking ID #9 status updated to CANCELLED.','\0','Booking Status Changed',18);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (74,'2026-12-07 06:57:15.398703','Booking ID #9 status updated to CANCELLED.','\0','Booking Status Changed',19);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (75,'2026-12-07 06:57:17.961242','Your payment of ¥4760.00 for Room 201 has been successfully refunded to your original payment method.','','Booking Refund Processed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (76,'2026-12-07 06:57:17.963086','Your booking reservation status for Room 201 has been updated to CANCELLED.','','Booking Status Updated',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (77,'2026-12-07 06:57:17.969369','Booking ID #8 status updated to CANCELLED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (78,'2026-12-07 06:57:17.977570','Booking ID #8 status updated to CANCELLED.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (79,'2026-12-07 06:57:17.984085','Booking ID #8 status updated to CANCELLED.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (80,'2026-12-07 06:57:17.991926','Booking ID #8 status updated to CANCELLED.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (81,'2026-12-07 06:57:17.996134','Booking ID #8 status updated to CANCELLED.','\0','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (83,'2026-12-07 06:57:44.304296','Customer 梓豪 张 created booking ID #10 for Xuguang Nanshan.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (84,'2026-12-07 06:57:44.310976','Customer 梓豪 张 created booking ID #10 for Xuguang Nanshan.','\0','New Booking Created',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (85,'2026-12-07 06:57:44.323344','Customer 梓豪 张 created booking ID #10 for Xuguang Nanshan.','\0','New Booking Created',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (86,'2026-12-07 06:57:44.327324','Customer 梓豪 张 created booking ID #10 for Xuguang Nanshan.','\0','New Booking Created',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (87,'2026-12-07 06:57:44.368443','Your payment of ¥4200 for Room 101 at Xuguang Nanshan is successful.','','Booking Payment Confirmed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (88,'2026-12-07 07:01:26.496105','Your payment of ¥4200.00 for Room 101 has been successfully refunded to your original payment method.','','Booking Refund Processed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (89,'2026-12-07 07:01:26.628599','Your booking reservation status for Room 101 has been updated to CANCELLED.','','Booking Status Updated',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (90,'2026-12-07 07:01:26.640416','Booking ID #10 status updated to CANCELLED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (91,'2026-12-07 07:01:26.656895','Booking ID #10 status updated to CANCELLED.','\0','Booking Status Changed',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (92,'2026-12-07 07:01:26.664346','Booking ID #10 status updated to CANCELLED.','\0','Booking Status Changed',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (93,'2026-12-07 07:01:26.673163','Booking ID #10 status updated to CANCELLED.','\0','Booking Status Changed',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (95,'2026-12-07 07:01:39.419003','Customer 梓豪 张 created booking ID #11 for Xuguang Nanshan.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (96,'2026-12-07 07:01:39.430149','Customer 梓豪 张 created booking ID #11 for Xuguang Nanshan.','\0','New Booking Created',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (97,'2026-12-07 07:01:39.436432','Customer 梓豪 张 created booking ID #11 for Xuguang Nanshan.','\0','New Booking Created',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (98,'2026-12-07 07:01:39.442125','Customer 梓豪 张 created booking ID #11 for Xuguang Nanshan.','\0','New Booking Created',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (99,'2026-12-07 07:01:39.505958','Your payment of ¥5950 for Room 101 at Xuguang Nanshan is successful.','','Booking Payment Confirmed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (100,'2026-12-07 07:01:46.744349','Your payment of ¥5950.00 for Room 101 has been successfully refunded to your original payment method.','\0','Booking Refund Processed',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (101,'2026-12-07 07:01:46.746861','Your booking reservation status for Room 101 has been updated to CANCELLED.','\0','Booking Status Updated',30);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (102,'2026-12-07 07:01:46.753584','Booking ID #11 status updated to CANCELLED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (103,'2026-12-07 07:01:46.760498','Booking ID #11 status updated to CANCELLED.','\0','Booking Status Changed',8);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (104,'2026-12-07 07:01:46.767503','Booking ID #11 status updated to CANCELLED.','\0','Booking Status Changed',9);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (105,'2026-12-07 07:01:46.772833','Booking ID #11 status updated to CANCELLED.','\0','Booking Status Changed',10);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (107,'2026-12-09 14:03:05.907000','Customer Khaviya Harislan created booking ID #12 for Weimingsong Pudong.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (108,'2026-12-09 14:03:05.909253','Customer Khaviya Harislan created booking ID #12 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (109,'2026-12-09 14:03:05.910761','Customer Khaviya Harislan created booking ID #12 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (110,'2026-12-09 14:03:05.912304','Customer Khaviya Harislan created booking ID #12 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (111,'2026-12-09 14:03:05.913818','Customer Khaviya Harislan created booking ID #12 for Weimingsong Pudong.','\0','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (112,'2026-12-09 14:03:06.086757','Your payment of ¥612.0 for Room 201 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (113,'2026-12-09 14:03:06.196346','Your payment of ¥612.00 for Room 201 has been successfully refunded to your original payment method.','\0','Booking Refund Processed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (114,'2026-12-09 14:03:06.198376','Your booking reservation status for Room 201 has been updated to CANCELLED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (115,'2026-12-09 14:03:06.203413','Booking ID #12 status updated to CANCELLED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (116,'2026-12-09 14:03:06.205821','Booking ID #12 status updated to CANCELLED.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (117,'2026-12-09 14:03:06.206802','Booking ID #12 status updated to CANCELLED.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (118,'2026-12-09 14:03:06.208011','Booking ID #12 status updated to CANCELLED.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (119,'2026-12-09 14:03:06.211148','Booking ID #12 status updated to CANCELLED.','\0','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (121,'2026-12-09 14:03:06.279406','Customer Khaviya Harislan created booking ID #13 for Weimingsong Pudong.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (122,'2026-12-09 14:03:06.281367','Customer Khaviya Harislan created booking ID #13 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (123,'2026-12-09 14:03:06.281367','Customer Khaviya Harislan created booking ID #13 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (124,'2026-12-09 14:03:06.282875','Customer Khaviya Harislan created booking ID #13 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (125,'2026-12-09 14:03:06.282875','Customer Khaviya Harislan created booking ID #13 for Weimingsong Pudong.','\0','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (126,'2026-12-09 14:03:06.308606','Your payment of ¥680.0 for Room 201 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (127,'2026-12-09 14:03:06.346938','Your booking reservation status for Room 201 has been updated to CHECKED_IN.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (128,'2026-12-09 14:03:06.348525','Booking ID #13 status updated to CHECKED_IN.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (129,'2026-12-09 14:03:06.350499','Booking ID #13 status updated to CHECKED_IN.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (130,'2026-12-09 14:03:06.350499','Booking ID #13 status updated to CHECKED_IN.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (131,'2026-12-09 14:03:06.352498','Booking ID #13 status updated to CHECKED_IN.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (132,'2026-12-09 14:03:06.353005','Booking ID #13 status updated to CHECKED_IN.','\0','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (133,'2026-12-09 14:03:06.386096','Your booking reservation status for Room 201 has been updated to COMPLETED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (134,'2026-12-09 14:03:06.388762','Booking ID #13 status updated to COMPLETED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (135,'2026-12-09 14:03:06.390733','Booking ID #13 status updated to COMPLETED.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (136,'2026-12-09 14:03:06.390733','Booking ID #13 status updated to COMPLETED.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (137,'2026-12-09 14:03:06.391953','Booking ID #13 status updated to COMPLETED.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (138,'2026-12-09 14:03:06.392944','Booking ID #13 status updated to COMPLETED.','\0','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (140,'2026-12-09 14:03:06.457076','Customer Khaviya Harislan created booking ID #14 for Weimingsong Pudong.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (141,'2026-12-09 14:03:06.458083','Customer Khaviya Harislan created booking ID #14 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (142,'2026-12-09 14:03:06.459633','Customer Khaviya Harislan created booking ID #14 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (143,'2026-12-09 14:03:06.460162','Customer Khaviya Harislan created booking ID #14 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (144,'2026-12-09 14:03:06.461314','Customer Khaviya Harislan created booking ID #14 for Weimingsong Pudong.','\0','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (145,'2026-12-09 14:03:06.483010','Your payment of ¥680.0 for Room 201 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (146,'2026-12-09 14:03:06.514523','Your refund of ¥680.00 for Booking ID: 14 has been processed.','\0','Refund Processed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (148,'2026-12-09 14:05:15.565369','Customer Khaviya Harislan created booking ID #15 for Weimingsong Pudong.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (149,'2026-12-09 14:05:15.567922','Customer Khaviya Harislan created booking ID #15 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (150,'2026-12-09 14:05:15.568930','Customer Khaviya Harislan created booking ID #15 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (151,'2026-12-09 14:05:15.570018','Customer Khaviya Harislan created booking ID #15 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (152,'2026-12-09 14:05:15.571059','Customer Khaviya Harislan created booking ID #15 for Weimingsong Pudong.','\0','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (153,'2026-12-09 14:05:15.730742','Your payment of ¥612.0 for Room 201 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (154,'2026-12-09 14:05:15.833422','Your payment of ¥612.00 for Room 201 has been successfully refunded to your original payment method.','\0','Booking Refund Processed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (155,'2026-12-09 14:05:15.835487','Your booking reservation status for Room 201 has been updated to CANCELLED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (156,'2026-12-09 14:05:15.838005','Booking ID #15 status updated to CANCELLED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (157,'2026-12-09 14:05:15.840076','Booking ID #15 status updated to CANCELLED.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (158,'2026-12-09 14:05:15.841102','Booking ID #15 status updated to CANCELLED.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (159,'2026-12-09 14:05:15.842119','Booking ID #15 status updated to CANCELLED.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (160,'2026-12-09 14:05:15.843150','Booking ID #15 status updated to CANCELLED.','\0','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (162,'2026-12-09 14:05:15.898234','Customer Khaviya Harislan created booking ID #16 for Weimingsong Pudong.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (163,'2026-12-09 14:05:15.901800','Customer Khaviya Harislan created booking ID #16 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (164,'2026-12-09 14:05:15.902965','Customer Khaviya Harislan created booking ID #16 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (165,'2026-12-09 14:05:15.902965','Customer Khaviya Harislan created booking ID #16 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (166,'2026-12-09 14:05:15.904376','Customer Khaviya Harislan created booking ID #16 for Weimingsong Pudong.','\0','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (167,'2026-12-09 14:05:15.930978','Your payment of ¥680.0 for Room 201 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (168,'2026-12-09 14:05:15.965319','Your booking reservation status for Room 201 has been updated to CHECKED_IN.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (169,'2026-12-09 14:05:15.967063','Booking ID #16 status updated to CHECKED_IN.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (170,'2026-12-09 14:05:15.969036','Booking ID #16 status updated to CHECKED_IN.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (171,'2026-12-09 14:05:15.970042','Booking ID #16 status updated to CHECKED_IN.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (172,'2026-12-09 14:05:15.971040','Booking ID #16 status updated to CHECKED_IN.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (173,'2026-12-09 14:05:15.971935','Booking ID #16 status updated to CHECKED_IN.','\0','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (174,'2026-12-09 14:05:16.004021','Your booking reservation status for Room 201 has been updated to COMPLETED.','\0','Booking Status Updated',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (175,'2026-12-09 14:05:16.005026','Booking ID #16 status updated to COMPLETED.','\0','Booking Status Changed',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (176,'2026-12-09 14:05:16.007013','Booking ID #16 status updated to COMPLETED.','\0','Booking Status Changed',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (177,'2026-12-09 14:05:16.007013','Booking ID #16 status updated to COMPLETED.','\0','Booking Status Changed',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (178,'2026-12-09 14:05:16.009070','Booking ID #16 status updated to COMPLETED.','\0','Booking Status Changed',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (179,'2026-12-09 14:05:16.009578','Booking ID #16 status updated to COMPLETED.','\0','Booking Status Changed',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (181,'2026-12-09 14:05:16.080532','Customer Khaviya Harislan created booking ID #17 for Weimingsong Pudong.','\0','New Booking Created',1);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (182,'2026-12-09 14:05:16.081521','Customer Khaviya Harislan created booking ID #17 for Weimingsong Pudong.','\0','New Booking Created',5);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (183,'2026-12-09 14:05:16.082837','Customer Khaviya Harislan created booking ID #17 for Weimingsong Pudong.','\0','New Booking Created',6);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (184,'2026-12-09 14:05:16.082837','Customer Khaviya Harislan created booking ID #17 for Weimingsong Pudong.','\0','New Booking Created',7);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (185,'2026-12-09 14:05:16.084346','Customer Khaviya Harislan created booking ID #17 for Weimingsong Pudong.','\0','New Booking Created',2);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (186,'2026-12-09 14:05:16.105252','Your payment of ¥680.0 for Room 201 at Weimingsong Pudong is successful.','\0','Booking Payment Confirmed',3);
INSERT INTO `notifications` (`notification_id`, `created_at`, `message`, `read_status`, `title`, `user_id`) VALUES (187,'2026-12-09 14:05:16.140700','Your refund of ¥680.00 for Booking ID: 17 has been processed.','\0','Refund Processed',3);
-- 【payments 数据】11 条支付记录 payment_id 1~11，与 bookings 1~11 一一对应（booking_id 相同）。
-- 状态分布：#1、#2、#7 为 COMPLETED（对应订单 #1、#2 已完成、#7 已入住）；其余 8 条为 REFUNDED（对应订单被取消后退款）；没有 FAILED 或 PENDING 的存量记录。
-- 支付方式：前 3 条是 FriMi、Dialog ezCash、mCash（原斯里兰卡项目的电子钱包遗留名称），#4 是 Bank Transfer，#5、#8、#9 是 Alipay，#6、#7、#10、#11 是 WeChat Pay。这是模拟支付，没有接真实网关，不会真的扣钱。
-- transaction_id：前 3 条是人工可读的 TXN-SEED-SL-01~03，后 8 条是运行支付时生成的 TXN-八位十六进制-三位十六进制；该列唯一，不允许两笔支付共用同一个流水号。
-- 金额与时间：amount 等于对应订单的 total_amount（1020.00、1320.00、1800.00、2450.00、4760.00、4550.00、4200.00、5950.00）；payment_date 比同订单的 booking_date 晚几十毫秒到几秒，符合「先建单再支付」的顺序。
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (1,1020.00,'2026-12-06 03:03:49.858625','FriMi','COMPLETED','TXN-SEED-SL-01',1);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (2,1320.00,'2026-12-06 03:03:49.879782','Dialog ezCash','COMPLETED','TXN-SEED-SL-02',2);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (3,1800.00,'2026-12-06 03:03:49.898374','mCash','REFUNDED','TXN-SEED-SL-03',3);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (4,2450.00,'2026-12-06 07:56:40.806862','Bank Transfer','REFUNDED','TXN-1F58CCA1-381',4);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (5,2450.00,'2026-12-06 08:30:30.125053','Alipay','REFUNDED','TXN-E82D498F-824',5);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (6,2100.00,'2026-12-06 08:42:39.501669','WeChat Pay','REFUNDED','TXN-1BED4492-DE0',6);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (7,2100.00,'2026-12-06 09:29:10.596371','WeChat Pay','COMPLETED','TXN-CE05A243-C37',7);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (8,4760.00,'2026-12-07 06:52:35.684288','Alipay','REFUNDED','TXN-1CCE7675-4EF',8);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (9,4550.00,'2026-12-07 06:57:02.507983','Alipay','REFUNDED','TXN-FD5EB0F6-F0D',9);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (10,4200.00,'2026-12-07 06:57:44.364879','WeChat Pay','REFUNDED','TXN-E623BA6D-2B0',10);
INSERT INTO `payments` (`payment_id`, `amount`, `payment_date`, `payment_method`, `payment_status`, `transaction_id`, `booking_id`) VALUES (11,5950.00,'2026-12-07 07:01:39.499210','WeChat Pay','REFUNDED','TXN-38944A89-C8E',11);
-- 【promotions 数据】2 条优惠活动，状态都是 ACTIVE：promotion_id=1 WELCOME10 减免 10%（2026-11-06 ~ 2027-06-06）；promotion_id=2 LUXURY25 减免 25%（2026-12-01 ~ 2027-01-05）。
-- 促销码就是 title，顾客在预订向导第 3 步输入（如 WELCOME10），系统忽略大小写匹配；起止日期都包含在有效期内。在演示时间点 2026 年 12 月，两条活动都在有效期内。
-- 注意 status 是 varchar(20) 不是 enum：可以存 ACTIVE、UPCOMING、EXPIRED 等字符串；管理页展示的 UPCOMING / EXPIRED 是读取时按当天日期临时推导的，不一定会写回数据库。
-- 老师可能追问：为什么两条都叫 ACTIVE 还可能已过期？→ status 是人工维护的字段，到期不会自动改；verifyPromoCode 校验发现过期时会写回 EXPIRED，但下单接口只查 status 是否为 ACTIVE，不再看日期。
INSERT INTO `promotions` (`promotion_id`, `discount_percentage`, `end_date`, `start_date`, `status`, `title`) VALUES (1,10.00,'2027-06-06','2026-11-06','ACTIVE','WELCOME10');
INSERT INTO `promotions` (`promotion_id`, `discount_percentage`, `end_date`, `start_date`, `status`, `title`) VALUES (2,25.00,'2027-01-05','2026-12-01','ACTIVE','LUXURY25');
-- 【reviews 数据】2 条评价：review_id=1 由用户 3 给酒店 1 打 5 分；review_id=2 由用户 4 给酒店 3 打 4 分；评价时间与种子生成时间一致（2026-12-06 03:03:49）。
-- 评论内容是英文原文（第一条还提到原项目的 Dambulla 地名），页面直接展示不翻译；rating 是 1~5 的整数。
-- 与 hotels.star_rating 的关系：种子评分 4.7~4.9 是手写的展示分，并不等于这两条评价算出的平均分（酒店 1 只有一条 5 分评价却显示 4.9）；只有通过系统提交或删除评价时，ReviewService 才会按该酒店全部评价重算平均分并写回 hotels.star_rating。
INSERT INTO `reviews` (`review_id`, `comment`, `created_date`, `rating`, `hotel_id`, `user_id`) VALUES (1,'Absolute paradise! The colonial architecture of Dambulla and the misty hills are out of this world. Highly recommend the Deluxe Room!','2026-12-06 03:03:49.906957',5,1,3);
INSERT INTO `reviews` (`review_id`, `comment`, `created_date`, `rating`, `hotel_id`, `user_id`) VALUES (2,'Excellent dining services and gorgeous garden views. Room service was slightly slow on Friday night, but overall a premium stay.','2026-12-06 03:03:49.919081',4,3,4);
-- 【room_amenities 数据】136 行关联，按 amenity_id 分组排列：每个 amenity_id 先列出它关联的所有 room_id，再换下一个 amenity_id。
-- 分布：amenity 1、3、4、8 各关联全部 20 个房间（每个 20 行）；amenity 2、5、6、7 各关联 14 个房间（跳过房间 1、5、10、15、18、20）；合计 4×20 + 4×14 = 136 行。
-- 没有 9、10、11 号设施的关联行：这三条设施在 amenities 表里存在，但演示数据没有给任何房间挂上。
-- 复合主键 (room_id, amenity_id) 保证不会出现重复的「房间-设施」配对；两个外键保证 room_id 和 amenity_id 都真实存在。
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (1,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (5,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (10,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (15,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (18,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (20,1);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,2);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (1,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (5,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (10,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (15,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (18,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (20,3);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (1,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (5,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (10,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (15,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (18,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (20,4);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,5);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,6);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,7);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (1,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (2,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (3,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (4,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (5,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (6,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (7,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (8,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (9,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (10,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (11,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (12,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (13,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (14,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (15,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (16,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (17,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (18,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (19,8);
INSERT INTO `room_amenities` (`room_id`, `amenity_id`) VALUES (20,8);
-- 【room_categories 数据】7 种房型 category_id 1~7：1 Standard Room（标准房）、2 Deluxe Room（豪华房）、3 Family Suite（家庭套房）、4 Executive Suite（行政套房）、5 Presidential Penthouse（总统顶层套房）、6 Presidential Suite（总统套房）、7 Superior Suite（高级套房）。
-- 每条带英文名称和一句英文简介；category_name 有唯一索引，不能重复。
-- 与 rooms 的对应：room 4 用分类 5，room 17 用分类 6，room 19 用分类 7，其余房间用分类 1~4。
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (1,'Standard Room','Classic comfort with modern touches, suitable for couples.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (2,'Deluxe Room','Spacious layouts, garden or mountain views, premium linens.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (3,'Family Suite','Separate living spaces and multiple beds, built for families.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (4,'Executive Suite','Luxury living areas, workspace, panoramic views, marble bathrooms.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (5,'Presidential Penthouse','The pinnacle of luxury. Private plunge pool, 24/7 butler service, private dining room.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (6,'Presidential Suite','Panoramic views, a private lounge, marble bathrooms, and 24/7 butler service.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (7,'Superior Suite','A spacious suite with a separate living area, garden views, and premium amenities.');
-- 【rooms 数据】20 间客房 room_id 1~20，按编号顺序插入，覆盖 8 家酒店：hotel 1 有 4 间（room 1~4）；hotel 2 有 3 间（5、6、17）；hotel 3 有 2 间（7、18）；hotel 4 有 2 间（8、19）；hotel 5 有 2 间（9、20）；hotel 6 有 3 间（10~12）；hotel 7 有 2 间（13、14）；hotel 8 有 2 间（15、16）。
-- 价格与规格：价格区间 280.00（room 10，禾光里 SIG-101 标准房）~ 1300.00（room 17，序光 303 总统套房）；capacity 2~4 人；floor_number 1~5 层；room_size 360~1500。
-- 房态：只有 room 1（未名颂 101）是 OCCUPIED，因为它对应 booking 7（CHECKED_IN）；其余 19 间都是 AVAILABLE。没有 BOOKED 或 MAINTENANCE 的种子房间，方便演示时自己下单或把房间改成维修。
-- 房号唯一性举例：同一家酒店内不能重号，不同酒店可以同名——hotel 1 的 room 1 和 hotel 2 的 room 5 都叫 101；hotel 2、3、4 的 room 17、18、19 都叫 303。
-- 图片列：一部分是 Unsplash 外链，一部分是本地路径（/rooms/room-201.jpg、/hotels/jiwusuo-w102.jpg、/hotels/xuguang-303.jpg 等）。
-- 外键：hotel_id 指向 hotels 1~8，category_id 指向 room_categories 1~7；room_id 又被后面的 room_amenities 与 bookings 引用。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (1,2,1,'https://images.unsplash.com/photo-1590490360182-c33d57733427?q=80&w=600&h=400&fit=crop',300.00,'101',400,'OCCUPIED',1,1);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (2,2,2,'/rooms/room-201.jpg',340.00,'201',550,'AVAILABLE',2,1);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (3,4,3,'https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?q=80&w=600&h=400&fit=crop',360.00,'301',850,'AVAILABLE',4,1);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (4,4,5,'https://images.unsplash.com/photo-1502672260266-1c1ef2d93688?q=80&w=600&h=400&fit=crop',370.00,'PH-1',1500,'AVAILABLE',5,1);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (5,2,1,'https://images.unsplash.com/photo-1618773928121-c32242e63f39?q=80&w=600&h=400&fit=crop',350.00,'101',380,'AVAILABLE',1,2);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (6,2,2,'https://images.unsplash.com/photo-1566665797739-1674de7a421a?q=80&w=600&h=400&fit=crop',350.00,'205',520,'AVAILABLE',2,2);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (7,2,3,'https://images.unsplash.com/photo-1591088398332-8a7791972843?q=80&w=600&h=400&fit=crop',330.00,'305',500,'AVAILABLE',2,3);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (8,2,2,'https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?q=80&w=600&h=400&fit=crop',360.00,'K-201',700,'AVAILABLE',4,4);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (9,2,1,'/hotels/jiwusuo-w102.jpg',350.00,'W-102',600,'AVAILABLE',2,5);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (10,2,1,'https://images.unsplash.com/photo-1618773928121-c32242e63f39?q=80&w=600&h=400&fit=crop',280.00,'SIG-101',420,'AVAILABLE',1,6);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (11,2,2,'https://images.unsplash.com/photo-1590490360182-c33d57733427?q=80&w=600&h=400&fit=crop',330.00,'SIG-201',580,'AVAILABLE',2,6);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (12,4,3,'https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?q=80&w=600&h=400&fit=crop',370.00,'SIG-301',900,'AVAILABLE',4,6);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (13,2,1,'/hotels/qike-deluxe.jpg',320.00,'BEN-101',520,'AVAILABLE',2,7);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (14,4,2,'https://images.unsplash.com/photo-1502672260266-1c1ef2d93688?q=80&w=600&h=400&fit=crop',370.00,'BEN-201',880,'AVAILABLE',4,7);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (15,2,1,'https://images.unsplash.com/photo-1618773928121-c32242e63f39?q=80&w=600&h=400&fit=crop',310.00,'NE-101',490,'AVAILABLE',2,8);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (16,2,2,'https://images.unsplash.com/photo-1566665797739-1674de7a421a?q=80&w=600&h=400&fit=crop',360.00,'NE-201',750,'AVAILABLE',4,8);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (17,4,3,'/hotels/xuguang-303.jpg',1300.00,'303',1200,'AVAILABLE',6,2);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (18,2,3,'/hotels/yujian-303.jpg',320.00,'303',380,'AVAILABLE',1,3);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (19,3,3,'/hotels/lixiangzhi-303.jpg',980.00,'303',650,'AVAILABLE',7,4);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (20,2,2,'/hotels/jiwusuo-w202.jpg',300.00,'W-202',360,'AVAILABLE',1,5);
-- 【staff 数据】25 名员工 staff_id 1~25：酒店 1~8 各 3 人（2 名 Receptionist 前台 + 1 名 Housekeeper 保洁），编号按酒店顺序排列——酒店 1 是 1~3、酒店 2 是 4~6、酒店 3 是 7~9、酒店 4 是 10~12、酒店 5 是 13~15、酒店 6 是 16~18、酒店 7 是 19~21、酒店 8 是 22~24；第 25 条是 staff@luxury.com（Vimalarajan Rajini，前台，酒店 1），即演示员工账号对应的人事记录。
-- 薪资 salary 在 1050.00（保洁）~ 3500.00（前台）之间；email 唯一。
-- 与 users 的对应：staff 1~24 的 email 分别对应 users 5~28（同邮箱、role=STAFF 的登录账号）；staff 25 对应 users 2（staff@luxury.com）。两表没有外键，只靠 email 对齐。
-- 通知怎么用到它：下单或订单状态变化时，系统按 assigned_hotel 找到该酒店员工，再按 email 找到 users 账号写通知，所以 notifications 里酒店 1 的员工接收人是 user 5、6、7。
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (1,'lydia@resorts.com','Lydia','Sterling','Receptionist',2130.00,1);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (2,'james@resorts.com','James','Alwis','Receptionist',3250.00,1);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (3,'kamal@resorts.com','Kamal','Perera','Housekeeper',1130.00,1);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (4,'markus@resorts.com','Markus','Vance','Receptionist',3130.00,2);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (5,'priyantha@resorts.com','Priyantha','Bandara','Receptionist',2000.00,2);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (6,'suresh@resorts.com','Suresh','Kumara','Housekeeper',1080.00,2);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (7,'anura@resorts.com','Anura','Fernando','Receptionist',2050.00,3);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (8,'sajith@resorts.com','Sajith','Silva','Receptionist',3000.00,3);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (9,'sunil@resorts.com','Sunil','Shantha','Housekeeper',1100.00,3);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (10,'kusal@resorts.com','Kusal','Mendis','Receptionist',2100.00,4);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (11,'ranil@resorts.com','Ranil','Jayawardene','Receptionist',3380.00,4);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (12,'mahela@resorts.com','Mahela','Silva','Housekeeper',1150.00,4);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (13,'suranga@resorts.com','Suranga','Lakmal','Receptionist',2030.00,5);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (14,'dinesh@resorts.com','Dinesh','Chandimal','Receptionist',3200.00,5);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (15,'roshan_h@resorts.com','Roshan','Perera','Housekeeper',1050.00,5);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (16,'ruwan@resorts.com','Ruwan','Silva','Receptionist',2380.00,6);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (17,'roshan_s@resorts.com','Roshan','Siriwardena','Receptionist',2080.00,6);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (18,'asanka@resorts.com','Asanka','Gunawardene','Housekeeper',1130.00,6);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (19,'nishantha@resorts.com','Nishantha','Perera','Receptionist',3380.00,7);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (20,'udaya@resorts.com','Udaya','Kumara','Receptionist',2130.00,7);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (21,'nuwan@resorts.com','Nuwan','Pradeep','Housekeeper',1180.00,7);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (22,'dilini@resorts.com','Dilini','Jayasekara','Receptionist',2250.00,8);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (23,'thilan@resorts.com','Thilan','Samarasinghe','Receptionist',3500.00,8);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (24,'chatura@resorts.com','Chatura','de Silva','Housekeeper',1200.00,8);
INSERT INTO `staff` (`staff_id`, `email`, `first_name`, `last_name`, `role`, `salary`, `assigned_hotel`) VALUES (25,'staff@luxury.com','Vimalarajan','Rajini','Receptionist',2250.00,1);
-- 【users 数据】30 个账号 id 1~30，全部 status=ACTIVE。角色分布：ADMIN 1 个、CUSTOMER 4 个、STAFF 25 个。
-- 演示账号（按邮箱识别）：id 1 admin@luxury.com 管理员 Akshaya Sanchith；id 2 staff@luxury.com 员工 Vimalarajan Rajini；id 3 customer@luxury.com 顾客 Khaviya Harislan（预订了订单 1、3~7）；id 4 jasmitha@example.com 顾客 Jasmitha Harislan（订单 2）。
-- 员工账号 id 5~28：邮箱为 lydia@resorts.com、james@resorts.com …… chatura@resorts.com，对应 staff 1~24，头像和手机号为空（NULL），只用于登录和接收通知。
-- 顾客账号 id 29、30：都叫「梓豪 张」、手机号相同，但邮箱不同——29 是 chenruiden@gmail.com（没有订单），30 是 3204559698@qq.com（下了订单 8~11）；这是两次注册留下的两个独立账号。
-- password 列：全部是初始密码的 BCrypt 哈希（$2a$ 开头、60 字符），数据库不保存明文；登录时用 BCrypt 比对。这里不抄录具体哈希值，演示密码以项目说明为准。
-- 时间列：created_at 是注册时间（种子账号集中在 2026-12-06，id 29、30 分别是 2026-12-07 04:15 和 06:52）；updated_at 是最后修改时间（id 3 在 2026-12-09 改过资料，所以两个时间不同）。
-- 被引用：bookings.user_id、favorites.user_id、reviews.user_id、notifications.user_id 都是外键指向 users.id。
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (1,'2026-12-06 03:03:45.528287','admin@luxury.com','Akshaya','Sanchith','$2a$10$av2MphPufzZqwsquWyQ2HOLSvQUDdftanAM3GHxaH27LLkHddeIXi','+86 138 0013 8000','https://images.unsplash.com/photo-1573496359142-b8d87734a5a2?q=80&w=150&h=150&fit=crop','ADMIN','ACTIVE','2026-12-06 03:03:45.528287');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (2,'2026-12-06 03:03:45.696623','staff@luxury.com','Vimalarajan','Rajini','$2a$10$qjGgBIB.Cr8eW659Qut1Kurm6fW7.Uc7fUkZtjd.1T5GGIUtTQzRe','+86 139 1234 5678','https://images.unsplash.com/photo-1560250097-0b93528c311a?q=80&w=150&h=150&fit=crop','STAFF','ACTIVE','2026-12-06 03:03:45.696623');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (3,'2026-12-06 03:03:45.819837','customer@luxury.com','Khaviya','Harislan','$2a$10$GZMl2PJ3fuqQnfv.IWIefuoaJO3P6SHv4.5IB3eu6YafRzDPdgHn2','+86 136 5555 0122','https://images.unsplash.com/photo-1494790108377-be9c29b29330?q=80&w=150&h=150&fit=crop','CUSTOMER','ACTIVE','2026-12-09 05:14:20.870567');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (4,'2026-12-06 03:03:45.945338','jasmitha@example.com','Jasmitha','Harislan','$2a$10$LyLUzffMaN57qkfbrpVMuu5DoMYP4eMgaz5SW1CNcdbjyCaNXm0G2','+86 137 5555 0133','https://images.unsplash.com/photo-1500648767791-00dcc994a43e?q=80&w=150&h=150&fit=crop','CUSTOMER','ACTIVE','2026-12-06 03:03:45.945338');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (5,'2026-12-06 03:03:46.718791','lydia@resorts.com','Lydia','Sterling','$2a$10$U9o9K/YE8iJ46ZFTExpguOytZBTdlaROFqXEanl994wsSXZ2ueiCu',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:46.718791');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (6,'2026-12-06 03:03:46.841877','james@resorts.com','James','Alwis','$2a$10$SahZb7WQBAk0m5.tdbIcv.fQ2Z.wHk43zOcUb0SGdwtSAm9gPhD1m',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:46.841877');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (7,'2026-12-06 03:03:46.964207','kamal@resorts.com','Kamal','Perera','$2a$10$3S1yzWdyN3SKpMfhlAdWOeckhCLXWgG1uB8bIGA7yPiA/shY5MwZy',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:46.964207');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (8,'2026-12-06 03:03:47.090487','markus@resorts.com','Markus','Vance','$2a$10$4UDEwoCqA.TX5LrQk1ap1.WMRGVAst./dnt4/tty0FGsFjcY.twI2',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.090487');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (9,'2026-12-06 03:03:47.215077','priyantha@resorts.com','Priyantha','Bandara','$2a$10$Zo4O4kGoxYRDUjAtW9hC4eWUSksitJZkQ1FPfwW.5YNm2TSao/eVC',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.215077');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (10,'2026-12-06 03:03:47.342231','suresh@resorts.com','Suresh','Kumara','$2a$10$sf9A0lEOCR5mUk.jdHt/jOTpRMBltQDS4xZ6jZ/1fM7RLKX4I0W16',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.342231');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (11,'2026-12-06 03:03:47.470378','anura@resorts.com','Anura','Fernando','$2a$10$MMzeuG5Mdw2vrb8qL.8gReV5LOZrnu1G65DLLuMQWA7p5fX5TJ8em',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.470378');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (12,'2026-12-06 03:03:47.603349','sajith@resorts.com','Sajith','Silva','$2a$10$ojqUYg2a8LejOGQpb4/21Ov7Er/Dzvj7.lhzFt5o7I04C/TwLZ8lO',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.603349');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (13,'2026-12-06 03:03:47.731745','sunil@resorts.com','Sunil','Shantha','$2a$10$pQJ0W9hj2GbXhvZn42vWZeFMumOH4sJptnCUBO9cOECoSw/bcar9C',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.732812');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (14,'2026-12-06 03:03:47.856846','kusal@resorts.com','Kusal','Mendis','$2a$10$fZG6dkmRiukftrZEpz5z6OrbFsb0Y9hXK5uO/0LCKFnPKfoaPq3AG',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.856846');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (15,'2026-12-06 03:03:47.983989','ranil@resorts.com','Ranil','Jayawardene','$2a$10$1qhM6KsUklE/z9zYlGiad.GcIZnN2kFJOQ5PiBm395K7IbhD5V/da',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:47.983989');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (16,'2026-12-06 03:03:48.112183','mahela@resorts.com','Mahela','Silva','$2a$10$HHzk6RgKjapp7kPgabLkseTqS3Le9g6OKg6qczlpAWqTQ/UiARyK2',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.112183');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (17,'2026-12-06 03:03:48.235554','suranga@resorts.com','Suranga','Lakmal','$2a$10$P49FfkcNxJdPY6YwFR11AuKb935RXjgj01BaEY6cNHO8qLDhCgNJq',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.235554');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (18,'2026-12-06 03:03:48.358745','dinesh@resorts.com','Dinesh','Chandimal','$2a$10$uzMWDxlilQV9Lq/J7xufF..8JSGvQMMKVzKdJavhD26dmoKYoC5MG',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.358745');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (19,'2026-12-06 03:03:48.483413','roshan_h@resorts.com','Roshan','Perera','$2a$10$hP9JDY32IxdCKJfAtHtWXO6YUB.tIC5ob5BPwekBRa0omjjNFASSS',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.483413');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (20,'2026-12-06 03:03:48.608885','ruwan@resorts.com','Ruwan','Silva','$2a$10$XbgxnLna8XrITqNKOTQ1Aua0AY.6LcDAPnbfyKZQtXSp8UiBhDASm',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.608885');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (21,'2026-12-06 03:03:48.736518','roshan_s@resorts.com','Roshan','Siriwardena','$2a$10$h0kPe7JHSUs2UHdk4/3kFOTBlgxBgkTTq2PQ6ejKWWFc1DwAMOS2y',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.736518');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (22,'2026-12-06 03:03:48.864624','asanka@resorts.com','Asanka','Gunawardene','$2a$10$ROkS6QZ/BZcY43gt78KXyuQV0HkBWZBu0DwJdT5MPwFGlydyG.Mb2',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.864624');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (23,'2026-12-06 03:03:48.990926','nishantha@resorts.com','Nishantha','Perera','$2a$10$oUZMQ7etPFcUIa7PF5AzcuAzgn/fwxW70r2.zApc17ihKGxRJw6h6',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:48.990926');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (24,'2026-12-06 03:03:49.113396','udaya@resorts.com','Udaya','Kumara','$2a$10$OiQS5ky9WLK9XPX/xjOnfOnnHXHxEyw6qPzQWBWCYfR2dd7ZbccyC',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:49.113396');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (25,'2026-12-06 03:03:49.451869','nuwan@resorts.com','Nuwan','Pradeep','$2a$10$D1unvCC5TKl3Easume7Y8.HVIzpSchwK3o7JmoemdrTXuCEvR7z4e',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:49.451869');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (26,'2026-12-06 03:03:49.582870','dilini@resorts.com','Dilini','Jayasekara','$2a$10$e8Kw0/SITwWdHmrLcgK7cunH9pHqZLZRWTj4rkYkiSjEwfLR3O9iy',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:49.582870');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (27,'2026-12-06 03:03:49.709830','thilan@resorts.com','Thilan','Samarasinghe','$2a$10$JuAXmAcJdTxrTRniAXHoaem3CukdgNAqGxZVGsMncTxbNzNeZarDy',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:49.709830');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (28,'2026-12-06 03:03:49.840873','chatura@resorts.com','Chatura','de Silva','$2a$10$pw7wREvzduEj9QsZLZ920ubkuaohiDWte1gaPWJzFKQDzFL5A1M3S',NULL,NULL,'STAFF','ACTIVE','2026-12-06 03:03:49.840873');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (29,'2026-12-07 04:15:29.344821','chenruiden@gmail.com','梓豪','张','$2a$10$05s05wOesDZY15R9fi23E.zGFnEaZNCfTwJhpEd8sIb2e6T1MepKa','+8618365627215',NULL,'CUSTOMER','ACTIVE','2026-12-07 04:15:29.344821');
INSERT INTO `users` (`id`, `created_at`, `email`, `first_name`, `last_name`, `password`, `phone`, `profile_image`, `role`, `status`, `updated_at`) VALUES (30,'2026-12-07 06:52:13.293000','3204559698@qq.com','梓豪','张','$2a$10$MQMKpcPbLtLPMM9SLInaz.fp4uQztiAIXC3z8FbgSlWYWMiTcgQbW','+8618365627215',NULL,'CUSTOMER','ACTIVE','2026-12-07 06:52:13.293000');

-- 数据导入结束：恢复当前连接的外键检查，与开头的 SET FOREIGN_KEY_CHECKS = 0 配对；之后所有业务读写（下单、支付、删除用户/房间等）都会重新受外键约束保护。
-- 脚本到此结束。如果之后手工补导数据，记得不要在关闭外键检查的连接里直接做业务操作，否则可能写入引用了不存在父记录的脏数据。
SET FOREIGN_KEY_CHECKS = 1;

