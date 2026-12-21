/*!999999\- enable the sandbox mode */ 

-- 【文件导读】seed.sql —— JSP 主站（backend-jsp）的演示种子数据，只有 INSERT，没有 CREATE TABLE
-- 1. 谁执行、什么时候执行：与 schema.sql 同一个入口 SchemaInitializer.initialize(dataSource)。它先探测 users 表：空库首次启动时才执行；
-- 先跑 schema.sql 建好 13 张表，紧接着跑本文件把演示数据灌进去。库里已经有 users 表时两个脚本都会被跳过，所以本文件不会每次启动重复插入，也不会覆盖你改过的数据。
-- 2. 文件性质：这是 mysqldump 的「只导数据」结果，按表名字母序排列：amenities → bookings → hotels → notifications → payments → promotions → reviews →
-- room_amenities → room_categories → rooms → staff → users。全部 INSERT 都带显式主键 id，方便外键按固定编号对应。
-- 3. 为什么可以「子表先插、父表后插」：bookings（引用 users、rooms）排在 hotels、rooms、users 前面。执行连接上关闭了外键检查
-- （SchemaInitializer 先执行 SET FOREIGN_KEY_CHECKS=0，跑完两个脚本再恢复 1），所以顺序不影响；注意本文件开头那几行 /*!40014 SET ... FOREIGN_KEY_CHECKS=0 */
-- 会被 SchemaInitializer.stripComments 整行丢掉，真正起作用的是初始化器自己的 SET。
-- 4. 解析注意：SchemaInitializer 先丢注释行（--、#、/*!、/*M! 开头），再按分号切语句（会识别字符串内的引号和转义）；本文件的 -- 注释行都独占整行，不会切进字符串字面量或 INSERT 元组。
-- 数据量：12 张表有数据、共 436 条 INSERT（amenities 11、bookings 11、hotels 8、notifications 173、payments 11、promotions 2、reviews 2、room_amenities 136、room_categories 7、rooms 20、staff 25、users 30）；favorites 表没有种子数据。
-- 5. 失败影响：某条 INSERT 失败（例如外键检查没关、字段类型不符）只记一条 warn 并继续，可能留下「少了一部分演示数据」的库；初始化没有整体事务，不会自动回滚。
-- 若看到数据不全，应删除空库后重启重新初始化。
-- 6. 安全说明：users.password 存的是初始密码的 BCrypt 哈希（$2a$10$ 开头），本注释不抄录任何哈希或明文凭据；登录校验在 AuthServlet 用 BCrypt.checkpw 完成。下文只说明演示账号的角色和用途，不写密码。
-- 7. 读法建议：本文件很长（约 469 行），主体是 173 条通知；按「表名 + 分组注释」跳读即可，重点看 users、hotels、rooms、bookings、payments 几组。
/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!40101 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*M!100616 SET @OLD_NOTE_VERBOSITY=@@NOTE_VERBOSITY, NOTE_VERBOSITY=0 */;

-- 【第 1 组：amenities 设施字典（11 行，id 1~11）】
-- 设施名称按字母序导出，所以 id 不是按顺序排列：8 号 24/7 Fitness Center 排第一、11 号 Bathtub 排第二……实际对应关系是：
-- 1 High-Speed WiFi、2 Infinity Pool Access、3 Climate Control A/C、4 Smart LED TV、5 Gourmet Mini Bar、6 Valet Parking、7 Private Garden Access、8 24/7 Fitness Center、9 Minibar、10 WiFi、11 Bathtub。
-- 命名上 1 号 High-Speed WiFi 与 10 号 WiFi、5 号 Gourmet Mini Bar 与 9 号 Minibar 语义相近，是历史数据留下的重复概念；唯一索引只拦完全相同的字符串。
-- 下面的 room_amenities 只引用了 1~8 号，9/10/11 号目前没有房间使用。schema 里 AUTO_INCREMENT=9 是导出旧快照，插到 id=11 后计数器会自动变成 12。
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

-- 【第 2 组：bookings 预订订单（11 行，id 1~11）】——它排在 hotels/rooms/users 之前，靠关闭外键检查才能插入，原因见文件导读。
-- 这 11 条订单全部满足 total_amount = rooms.price_per_night × 晚数（离店日不计入），且没有使用优惠码。逐条业务含义：
-- #1 COMPLETED，用户 3，房间 2（酒店 1 的 201，340 元/晚），2026-10-06 → 10-09 共 3 晚，2 人，1020.00 元；已退房完成，是评价 1 的「已完成入住」资格来源。
-- #2 COMPLETED，用户 4，房间 7（酒店 3 的 305，330 元/晚），2026-11-06 → 11-10 共 4 晚，2 人，1320.00 元；是评价 2 的资格来源。
-- #3 CANCELLED，用户 3，房间 3（酒店 1 的 301，360 元/晚），2026-12-11 → 12-16 共 5 晚，2 人，1800.00 元；对应支付 3 已退款。
-- #4 CANCELLED，用户 3，房间 5（酒店 2 的 101，350 元/晚），2026-12-06 → 12-13 共 7 晚，1 人，2450.00 元；对应支付 4 已退款。
-- #5 CANCELLED，用户 3，房间 6（酒店 2 的 205，350 元/晚），2026-12-06 → 12-13 共 7 晚，1 人，2450.00 元；对应支付 5 已退款。
-- #6 CANCELLED，用户 3，房间 1（酒店 1 的 101，300 元/晚），2026-12-13 → 12-20 共 7 晚，1 人，2100.00 元；对应支付 6 已退款。
-- #7 CHECKED_IN，用户 3，房间 1（300 元/晚），2026-12-06 → 12-13 共 7 晚，1 人，2100.00 元；唯一「已入住」订单，所以 rooms 表里房间 1 的存储房态是 OCCUPIED，支付 7 为 COMPLETED。
-- #8~#11 都属于用户 30（梓豪 张），全部 CANCELLED：房间 2（340×14=4760.00，12-12 → 12-26）、房间 9（350×13=4550.00，12-11 → 12-24）、
-- 房间 5（350×12=4200.00，12-08 → 12-20）、房间 5（350×17=5950.00，12-09 → 12-26），对应支付 8~11 都是 REFUNDED。
-- 老师可能追问：为什么 #1、#2 的入住日（10-06、11-06）比下单时间（2026-12-06）还早？——正常页面下单会拒绝「入住日早于今天」，这两条是种子数据直接写入的历史订单，
-- 专门用来演示「已完成订单可写评价」；同理 seed 中没有 PENDING/CONFIRMED 订单，要演示支付流程需在页面新下一单（新订单 id 从 12 开始）。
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


-- 【第 3 组：hotels 酒店（8 行，id 1~8）】8 家酒店分别位于上海、深圳、武汉、济南、青岛、北京、广州、杭州，每行同时有英文列和 _zh 中文列。
-- 1 浦东新区未名颂 Weimingsong Pudong（上海，Pudong New Area，4.9 星，/hotels/weimingsong.jpg）
-- 2 南山区序光 Xuguang Nanshan（深圳，Nanshan District，4.8 星，/hotels/xuguang.jpg）
-- 3 武昌区屿间 Yujian Wuchang（武汉，Wuchang District，4.7 星，/hotels/yujian.jpg）
-- 4 历下区里巷志 Lixiangzhi Lixia（济南，Lixia District，4.8 星，/hotels/lixiangzhi.jpg）
-- 5 市南区集物所 Jiwusuo Shinan（青岛，Shinan District，4.7 星，/hotels/jiwusuo.png）
-- 6 东城区禾光里 Heguangli Dongcheng（北京，Dongcheng District，4.9 星，/hotels/heguangli.jpg）
-- 7 海珠区栖刻 Qike Haizhu（广州，Haizhu District，4.8 星，/hotels/qike.jpg）
-- 8 上城区舍予 Sheyu Shangcheng（杭州，Shangcheng District，4.9 星，/hotels/sheyu.jpg）
-- 注意：country 列填的是「区名」而不是国家（country_zh 也是中文区名），首页按 country 搜索实际是按区筛选；email 列只是酒店联系邮箱（部分域名仍是早期模板的 @lantinghotel.com），不能用于登录。
-- star_rating 是 4.7~4.9 的展示值；只有当某酒店通过 ReviewService 新增/删除评价时才会被重算覆盖（例如给酒店 1 再写一条评价后，星级会变成所有评价评分的平均值）。
-- 8 家酒店的 created_at 集中在 2026-12-06 03:03:46，说明它们是初始化脚本一次性写入的。
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (1,'No. 1 Century Avenue, Pudong New Area, Shanghai','Shanghai','+86 138 1688 3721','Pudong New Area','2026-12-06 03:03:46.043129','Combining the ease of home with the professionalism of a hotel, we create immersive living scenes through heartfelt expression, thoughtful design, unconventional details, and diverse mixed-use offerings, providing aspiring explorers with constant inspiration and richer possibilities.','dambulla@lantinghotel.com','Weimingsong Pudong','/hotels/weimingsong.jpg',4.9,'上海市浦东新区世纪大道1号','上海','浦东新区','融合了Home的轻松自在和Hotel的专业品质，通过忠于内心的表达、别有巧思的设计、打破常规的细节和多元复合的业态，打造浸润式的生活场景。为有志阶层探索精彩世界提供源源不断的灵感和更多丰富的可能性。','浦东新区未名颂');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (2,'No. 9037 Shennan Avenue, Nanshan District, Shenzhen','Shenzhen','+86 139 2688 5390','Nanshan District','2026-12-06 03:03:46.050693','Perfectly positioned with a distinctive artistic sensibility, we serve those who pursue a refined quality of life, gathering the quiet strength of inner calm.','ella@lantinghotel.com','Xuguang Nanshan','/hotels/xuguang.jpg',4.8,'深圳市南山区深南大道9037号','深圳','南山区','坐拥完美的地理优势，具有独特的艺术品位，专注服务于对生活品质有追求的人群，凝聚内心宁静的力量','南山区序光');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (3,'No. 1 Sheshan Xishanpo, Wuchang District, Wuhan','Wuhan','+86 137 8755 6412','Wuchang District','2026-12-06 03:03:46.060465','Departing from the water imagery of lan, Yu builds a more universal sense of separation and exclusivity; Jian replaces the subtlety of hidden with a direct statement of both physical and psychological distance. The name carries an innate sense of spatial coordinates, evoking a spiritual island away from daily life without further explanation, and meeting contemporary desires for micro-retreats and light escapes.','haputale@lantinghotel.com','Yujian Wuchang','/hotels/yujian.jpg',4.7,'武汉市武昌区蛇山西山坡特1号','武汉','武昌区','脱离“澜”的水意象，用“屿”构建更普世的隔离感与专属感；“间”替代“隐”的含蓄，直接点明“物理与心理的双重距离”。名字自带空间坐标感，无需额外解释即可让人联想到“远离日常的精神岛屿”，契合当代人对“微度假”“轻避世”的需求。','武昌区屿间');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (4,'No. 1 Baotuquan South Road, Lixia District, Jinan','Jinan','+86 136 8166 2048','Lixia District','2026-12-06 03:03:46.068016','Pop-up shops by local curators, open-air rooftop cinema, and city walking maps co-created by guests make this a living archive of youth culture.','kandy@lantinghotel.com','Lixiangzhi Lixia','/hotels/lixiangzhi.jpg',4.8,'济南市历下区趵突泉南路1号','济南','历下区','本地主理人快闪店、屋顶露天电影、住客共创的城市漫游地图，是青年文化的活态档案馆','历下区里巷志');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (5,'No. 8 Laiyang Road, Shinan District, Qingdao','Qingdao','+86 135 8577 3196','Shinan District','2026-12-06 03:03:46.077543','Test-sleep-ready emerging designer furniture, rotating monthly themed exhibitions, and a permanent wall displaying guest works create an ever-running showcase of life aesthetics.','anuradhapura@lantinghotel.com','Jiwusuo Shinan','/hotels/jiwusuo.png',4.7,'青岛市市南区莱阳路8号','青岛','市南区','可试睡的新锐设计师家具、每月更换的主题展览、住客作品永久陈列墙，是永不落幕的生活美学提案现场。','市南区集物所');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (6,'East Chang\'an Avenue, Dongcheng District, Beijing','Beijing','+86 138 6522 8847','Dongcheng District','2026-12-06 03:03:46.084935','A pick-your-own organic garden, parent-child craft workshops, and age-tiered nature exploration trails make this a growth community that nourishes family bonds.','sigiriya@lantinghotel.com','Heguangli Dongcheng','/hotels/heguangli.jpg',4.9,'北京市东城区东长安街','北京','东城区','可采摘的有机菜园、父母与孩子共创的手作工坊、按年龄分层的自然探索路线，是滋养亲子关系的成长社区。','东城区禾光里');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (7,'No. 222 Yuejiang West Road, Haizhu District, Guangzhou','Guangzhou','+86 139 3866 7521','Haizhu District','2026-12-06 03:03:46.092194','Modular spaces that adapt on demand, a community late-night canteen, and flexible leases with worry-free changes make this an instant anchor of belonging for urban nomads.','matale@lantinghotel.com','Qike Haizhu','/hotels/qike.jpg',4.8,'广州市海珠区阅江西路222号','广州','海珠区','可按需切换的模块化空间、社区共享的深夜食堂、灵活租期的无忧退改服务，是城市游牧者的“即时归属支点”','海珠区栖刻');
INSERT INTO `hotels` (`hotel_id`, `address`, `city`, `contact_number`, `country`, `created_at`, `description`, `email`, `hotel_name`, `image`, `star_rating`, `address_zh`, `city_zh`, `country_zh`, `description_zh`, `hotel_name_zh`) VALUES (8,'Block A, Civic Center, No. 18 Jiefang East Road, Shangcheng District, Hangzhou','Hangzhou','+86 137 8699 4230','Shangcheng District','2026-12-06 03:03:46.100698','Handwritten local living guides from the host, a no-menu home-style table, and take-home local souvenirs make this a spiritual haven against standardization.','nuwaraeliya@lantinghotel.com','Sheyu Shangcheng','/hotels/sheyu.jpg',4.9,'杭州市上城区解放东路18号市民中心A座','杭州','上城区','主理人手写的在地生活指南、无菜单的家常餐桌、可带走的在地风物伴手礼，是反标准化的精神栖息地。','上城区舍予');
-- 【第 4 组：notifications 站内通知（173 行，id 2~187，有 13 个跳号：7、31、43、56、63、82、94、106、120、139、147、161、180）】
-- 这组数据不是手写的，是演示运行过程中由业务代码自动写入的历史通知快照；按 notification_id 从小到大排列，时间跨度 2026-12-06 03:03 ~ 2026-12-09 14:05。
-- 每条通知有标题 title、正文 message、收件人 user_id、read_status（bit(1)：0 未读、1 已读）。导出文件里未读/已读分别用二进制转义字节表示，读取时按 0/1 理解即可。
-- 标题共 6 种（合计 173 条）：New Booking Created 64 条（下单时通知管理员和酒店员工）、Booking Payment Confirmed 14 条（支付成功通知顾客）、
-- Booking Refund Processed 10 条（用户取消已支付订单时自动退款通知顾客）、Booking Status Updated 15 条（订单状态变化通知顾客）、
-- Booking Status Changed 68 条（订单状态变化通知管理员和酒店员工）、Refund Processed 2 条（管理员调用退款接口 /api/payments/{id}/refund 的通知）。
-- 收件人为什么是这些 user_id：通知管理员 → 查 users 里 role='ADMIN' 的 id 1；通知酒店员工 → 用 staff JOIN users ON u.email = s.email 且 s.assigned_hotel = 房间所属酒店。
-- 例如酒店 1 的员工账号是 users 5、6、7 加上 users 2（staff@luxury.com 也在酒店 1），所以订单 6/7/8/12~17 的通知发给 1、2、5、6、7；
-- 酒店 2（房间 5、6）对应 users 8、9、10；酒店 5（房间 9）对应 users 17、18、19。订单 1、3~7 的顾客是 user 3，订单 2 的顾客是 user 4，订单 8~11 的顾客是 user 30。
-- 典型记录：id 2~5 是订单 #4 的「New Booking Created」（发给 1、8、9、10），id 6 是给 user 3 的「Your payment of ¥2450 for Room 101 at Xuguang Nanshan is successful.」；
-- id 13~18 是订单 #5 取消的完整链条：13 退款、14 顾客状态更新、15~18 通知管理员/员工；id 49~55 是订单 #7 支付并办理入住 CHECKED_IN 的通知。
-- 后段 id 107 起（2026-12-09 14:03~14:05）记录的是订单 #12~#17 的操作：这些订单号在 bookings 表里并不存在（bookings 只导出了 1~11），
-- 说明通知表比订单表保留了更晚的运行记录；因为 notifications 只外键关联 user_id、不关联 booking_id，所以不影响数据完整性。其中 id 146、187 的标题是 Refund Processed（管理员退款接口），
-- 与前面取消订单产生的 Booking Refund Processed 不是同一段代码写入的。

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

-- 【第 5 组：payments 支付记录（11 行，id 1~11，与 bookings 1~11 一一对应）】
-- 金额与订单 total_amount 完全一致；payment_status：1、2、7 为 COMPLETED（对应已完成/已入住的订单），3~6、8~11 为 REFUNDED（对应已取消订单，取消时自动退款）。
-- payment_method：1 FriMi、2 Dialog ezCash、3 mCash 是早期模板留下的斯里兰卡电子钱包名称；4 Bank Transfer 银行转账；5/8/9 Alipay 支付宝；6/7/10/11 WeChat Pay 微信支付。
-- transaction_id：1~3 是 TXN-SEED-SL-01~03（种子手写），4~11 是形如 TXN-1F58CCA1-381 的运行时生成交易号（PaymentService 用 TXN- + UUID 前 12 位生成），受唯一索引保护不能重复。
-- payment_date 都略晚于同订单的 booking_date（毫秒级），模拟「先下单、紧接着支付」；订单 7 支付成功且未取消，是唯一一笔在住订单的支付。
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

-- 【第 6 组：promotions 优惠活动（2 行，id 1~2）】title 同时就是优惠码（无单独 code 列），匹配忽略大小写。
-- id 1：WELCOME10，减 10.00%，2026-11-06 ~ 2027-06-06，status=ACTIVE；id 2：LUXURY25，减 25.00%，2026-12-01 ~ 2027-01-05，status=ACTIVE。
-- 以今天 2026-12-21 看，两条都在有效期内；LUXURY25 结束更早（2027-01-05），到期后若有人用 verify 接口校验，会被自动把 status 改成 EXPIRED。
-- 举例：房间 201 每晚 340 元住 2 晚原价 680.00 元，用 WELCOME10 后 680×0.9=612.00 元，用 LUXURY25 后 680×0.75=510.00 元（通知里出现的 ¥612.0 就是这种折扣订单的金额）。
INSERT INTO `promotions` (`promotion_id`, `discount_percentage`, `end_date`, `start_date`, `status`, `title`) VALUES (1,10.00,'2027-06-06','2026-11-06','ACTIVE','WELCOME10');
INSERT INTO `promotions` (`promotion_id`, `discount_percentage`, `end_date`, `start_date`, `status`, `title`) VALUES (2,25.00,'2027-01-05','2026-12-01','ACTIVE','LUXURY25');

-- 【第 7 组：reviews 酒店评价（2 行，id 1~2）】两条评价的「用户 + 酒店」组合都满足 ReviewService 的资格校验（该用户在该酒店有 COMPLETED 订单）：
-- id 1：用户 3 评价酒店 1（未名颂），rating=5，评论夸建筑与山景并推荐 Deluxe Room；对应用户 3 的已完成订单 #1（住酒店 1 的房间 2）。
-- id 2：用户 4 评价酒店 3（屿间），rating=4，评论说餐饮和花园景观很好、周五晚客房服务稍慢；对应用户 4 的已完成订单 #2（住酒店 3 的房间 7）。
-- 两条评论的英文内容提到 Dambulla 等斯里兰卡地名，是早期模板遗留的文案，不代表酒店真实位置；created_date 都是 2026-12-06 03:03:49。
-- 注意 hotels.star_rating（4.9、4.7）并没有等于这里两条评价的平均分（5.0、4.0），因为种子里的星级是手工展示值；只有再次新增/删除评价时 ReviewService 才会重算并覆盖。
INSERT INTO `reviews` (`review_id`, `comment`, `created_date`, `rating`, `hotel_id`, `user_id`) VALUES (1,'Absolute paradise! The colonial architecture of Dambulla and the misty hills are out of this world. Highly recommend the Deluxe Room!','2026-12-06 03:03:49.906957',5,1,3);
INSERT INTO `reviews` (`review_id`, `comment`, `created_date`, `rating`, `hotel_id`, `user_id`) VALUES (2,'Excellent dining services and gorgeous garden views. Room service was slightly slow on Friday night, but overall a premium stay.','2026-12-06 03:03:49.919081',4,3,4);

-- 【第 8 组：room_amenities 房间-设施关联（136 行，按 amenity_id 从 1 到 8 分组，再按 room_id 升序）】
-- 每行是一对 (room_id, amenity_id)，联合主键保证同一房间同一设施只出现一次。下面按设施分组，每组开头都有一句说明。
-- amenity 1（High-Speed WiFi）：房间 1~20 全部关联，共 20 行。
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
-- amenity 2（Infinity Pool Access）：房间 2、3、4、6、7、8、9、11、12、13、14、16、17、19，共 14 行；1、5、10、15、18、20 未配。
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
-- amenity 3（Climate Control A/C）：房间 1~20 全部关联，共 20 行。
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
-- amenity 4（Smart LED TV）：房间 1~20 全部关联，共 20 行。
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
-- amenity 5（Gourmet Mini Bar）：与 amenity 2 相同的 14 间房（2、3、4、6、7、8、9、11、12、13、14、16、17、19）。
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
-- amenity 6（Valet Parking）：同样是上述 14 间房。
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
-- amenity 7（Private Garden Access）：同样是上述 14 间房。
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
-- amenity 8（24/7 Fitness Center）：房间 1~20 全部关联，共 20 行。
-- 以上共 20×4 + 14×4 = 136 行；amenity 9、10、11 没有出现在本组，所以它们是没有被任何房间使用的字典项。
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

-- 【第 9 组：room_categories 房型分类（7 行，id 1~7）】全局字典，所有酒店共用；rooms.category_id 引用这里的 category_id。
-- 1 Standard Room 标准房（Classic comfort with modern touches, suitable for couples.）
-- 2 Deluxe Room 豪华房（Spacious layouts, garden or mountain views, premium linens.）
-- 3 Family Suite 家庭套房（Separate living spaces and multiple beds, built for families.）——seed 的 20 间房里暂时没有使用这个房型。
-- 4 Executive Suite 行政套房（Luxury living areas, workspace, panoramic views, marble bathrooms.）
-- 5 Presidential Penthouse 总统顶层套房（Private plunge pool, 24/7 butler service, private dining room.）——只有房间 4（酒店 1 的 PH-1）使用。
-- 6 Presidential Suite 总统套房（Panoramic views, private lounge, marble bathrooms, 24/7 butler service.）——房间 17（酒店 2 的 303）使用。
-- 7 Superior Suite 高级套房（Separate living area, garden views, premium amenities.）——房间 19（酒店 4 的 303）使用。
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (1,'Standard Room','Classic comfort with modern touches, suitable for couples.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (2,'Deluxe Room','Spacious layouts, garden or mountain views, premium linens.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (3,'Family Suite','Separate living spaces and multiple beds, built for families.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (4,'Executive Suite','Luxury living areas, workspace, panoramic views, marble bathrooms.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (5,'Presidential Penthouse','The pinnacle of luxury. Private plunge pool, 24/7 butler service, private dining room.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (6,'Presidential Suite','Panoramic views, a private lounge, marble bathrooms, and 24/7 butler service.');
INSERT INTO `room_categories` (`category_id`, `category_name`, `description`) VALUES (7,'Superior Suite','A spacious suite with a separate living area, garden views, and premium amenities.');

-- 【第 10 组：rooms 房间（20 行，id 1~20）】价格单位是「元/晚」，room_size 页面按平方英尺显示；room_status 存储值除房间 1 为 OCCUPIED 外其余都是 AVAILABLE。
-- 房间 1~16 大致按酒店顺序排列：酒店 1 有 1~4（101 标准房 300、201 豪华房 340、301 行政套房 360、PH-1 总统顶层套房 370，楼层 1/2/3/5，容量 2/2/4/4）；
-- 房间 1 是 OCCUPIED，因为订单 7（CHECKED_IN）正在住；其他订单都是已完成或已取消，所以其余房间存储为 AVAILABLE。
-- 房间号在不同酒店可以重复：酒店 1、2 都有 101，酒店 2、3、4 都有 303，这正是唯一索引建在 (hotel_id, room_number) 而不是单独 room_number 上的原因。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (1,2,1,'https://images.unsplash.com/photo-1590490360182-c33d57733427?q=80&w=600&h=400&fit=crop',300.00,'101',400,'OCCUPIED',1,1);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (2,2,2,'/rooms/room-201.jpg',340.00,'201',550,'AVAILABLE',2,1);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (3,4,3,'https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?q=80&w=600&h=400&fit=crop',360.00,'301',850,'AVAILABLE',4,1);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (4,4,5,'https://images.unsplash.com/photo-1502672260266-1c1ef2d93688?q=80&w=600&h=400&fit=crop',370.00,'PH-1',1500,'AVAILABLE',5,1);
-- 酒店 2（序光，深圳）的 5 号房 101（标准房，350 元/晚，380 平方英尺，1 楼，2 人）和 6 号房 205（豪华房，350 元/晚，520 平方英尺，2 楼，2 人）；它的第三间房 17 号放在后面（303 总统套房）。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (5,2,1,'https://images.unsplash.com/photo-1618773928121-c32242e63f39?q=80&w=600&h=400&fit=crop',350.00,'101',380,'AVAILABLE',1,2);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (6,2,2,'https://images.unsplash.com/photo-1566665797739-1674de7a421a?q=80&w=600&h=400&fit=crop',350.00,'205',520,'AVAILABLE',2,2);
-- 酒店 3（屿间，武汉）的 7 号房 305（豪华房，330 元/晚，500 平方英尺，3 楼，2 人）；它的另一间 18 号房（303 标准房）在后面。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (7,2,3,'https://images.unsplash.com/photo-1591088398332-8a7791972843?q=80&w=600&h=400&fit=crop',330.00,'305',500,'AVAILABLE',2,3);
-- 酒店 4（里巷志，济南）的 8 号房 K-201（行政套房，360 元/晚，700 平方英尺，2 楼，2 人）；它的另一间 19 号房（303 高级套房）在后面。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (8,2,2,'https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?q=80&w=600&h=400&fit=crop',360.00,'K-201',700,'AVAILABLE',4,4);
-- 酒店 5（集物所，青岛）的 9 号房 W-102（豪华房，350 元/晚，600 平方英尺，1 楼，2 人）；它的另一间 20 号房（W-202 标准房）在后面。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (9,2,1,'/hotels/jiwusuo-w102.jpg',350.00,'W-102',600,'AVAILABLE',2,5);
-- 酒店 6（禾光里，北京）的 10~12 号房：SIG-101（标准房，280 元/晚，420 平方英尺，1 楼，2 人）、SIG-201（豪华房，330 元/晚，580 平方英尺，2 楼，2 人）、SIG-301（行政套房，370 元/晚，900 平方英尺，3 楼，4 人）。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (10,2,1,'https://images.unsplash.com/photo-1618773928121-c32242e63f39?q=80&w=600&h=400&fit=crop',280.00,'SIG-101',420,'AVAILABLE',1,6);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (11,2,2,'https://images.unsplash.com/photo-1590490360182-c33d57733427?q=80&w=600&h=400&fit=crop',330.00,'SIG-201',580,'AVAILABLE',2,6);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (12,4,3,'https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?q=80&w=600&h=400&fit=crop',370.00,'SIG-301',900,'AVAILABLE',4,6);
-- 酒店 7（栖刻，广州）的 13、14 号房：BEN-101（豪华房，320 元/晚，520 平方英尺，1 楼，2 人）、BEN-201（行政套房，370 元/晚，880 平方英尺，2 楼，4 人）。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (13,2,1,'/hotels/qike-deluxe.jpg',320.00,'BEN-101',520,'AVAILABLE',2,7);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (14,4,2,'https://images.unsplash.com/photo-1502672260266-1c1ef2d93688?q=80&w=600&h=400&fit=crop',370.00,'BEN-201',880,'AVAILABLE',4,7);
-- 酒店 8（舍予，杭州）的 15、16 号房：NE-101（豪华房，310 元/晚，490 平方英尺，1 楼，2 人）、NE-201（行政套房，360 元/晚，750 平方英尺，2 楼，2 人）。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (15,2,1,'https://images.unsplash.com/photo-1618773928121-c32242e63f39?q=80&w=600&h=400&fit=crop',310.00,'NE-101',490,'AVAILABLE',2,8);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (16,2,2,'https://images.unsplash.com/photo-1566665797739-1674de7a421a?q=80&w=600&h=400&fit=crop',360.00,'NE-201',750,'AVAILABLE',4,8);
-- 后补的 17~20 号房（所以酒店 2~5 的房间 id 不连续）：17 酒店 2 的 303 总统套房（1300 元/晚，全场最贵，1200 平方英尺，3 楼，4 人）；
-- 18 酒店 3 的 303 标准房（320 元/晚，380 平方英尺，3 楼，2 人）；19 酒店 4 的 303 高级套房（980 元/晚，650 平方英尺，3 楼，3 人）；20 酒店 5 的 W-202 标准房（300 元/晚，360 平方英尺，2 楼，2 人）。
-- 图片列混用了 Unsplash 外链和项目内 /hotels/...、/rooms/... 本地路径，不影响功能，页面直接用 img 标签加载。
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (17,4,3,'/hotels/xuguang-303.jpg',1300.00,'303',1200,'AVAILABLE',6,2);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (18,2,3,'/hotels/yujian-303.jpg',320.00,'303',380,'AVAILABLE',1,3);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (19,3,3,'/hotels/lixiangzhi-303.jpg',980.00,'303',650,'AVAILABLE',7,4);
INSERT INTO `rooms` (`room_id`, `capacity`, `floor_number`, `image`, `price_per_night`, `room_number`, `room_size`, `room_status`, `category_id`, `hotel_id`) VALUES (20,2,2,'/hotels/jiwusuo-w202.jpg',300.00,'W-202',360,'AVAILABLE',1,5);

-- 【第 11 组：staff 员工人事档案（25 行，id 1~25）】岗位 role 是自由文本，这里只有 Receptionist（前台接待员）和 Housekeeper（客房清洁员）两种；salary 单位元/月。
-- 前 24 行按酒店 1→8 排列，每家酒店 3 人（2 名 Receptionist + 1 名 Housekeeper），assigned_hotel 依次是 1~8：
-- 酒店 1：1 Lydia Sterling（Receptionist，2130）、2 James Alwis（Receptionist，3250）、3 Kamal Perera（Housekeeper，1130）；
-- 酒店 2：4 Markus Vance（Receptionist，3130）、5 Priyantha Bandara（Receptionist，2000）、6 Suresh Kumara（Housekeeper，1080）；
-- 酒店 3：7 Anura Fernando（Receptionist，2050）、8 Sajith Silva（Receptionist，3000）、9 Sunil Shantha（Housekeeper，1100）；
-- 酒店 4：10 Kusal Mendis（Receptionist，2100）、11 Ranil Jayawardene（Receptionist，3380）、12 Mahela Silva（Housekeeper，1150）；
-- 酒店 5：13 Suranga Lakmal（Receptionist，2030）、14 Dinesh Chandimal（Receptionist，3200）、15 Roshan Perera（Housekeeper，1050）；
-- 酒店 6：16 Ruwan Silva（Receptionist，2380）、17 Roshan Siriwardena（Receptionist，2080）、18 Asanka Gunawardene（Housekeeper，1130）；
-- 酒店 7：19 Nishantha Perera（Receptionist，3380）、20 Udaya Kumara（Receptionist，2130）、21 Nuwan Pradeep（Housekeeper，1180）；
-- 酒店 8：22 Dilini Jayasekara（Receptionist，2250）、23 Thilan Samarasinghe（Receptionist，3500）、24 Chatura de Silva（Housekeeper，1200）。
-- 第 25 行是演示员工账号 staff@luxury.com（Vimalarajan Rajini，Receptionist，2250，归属酒店 1），它对应 users.id=2，所以不像前 24 人那样按顺序对应 users 5~28。
-- 前 24 行的邮箱 lydia@resorts.com ~ chatura@resorts.com 与 users 表 id 5~28 一一对应；NotificationDao 就是靠「邮箱相同」把 staff 档案和 users 登录账号连起来，再按 assigned_hotel 决定谁能收到某酒店的订单通知。
-- Housekeeper 虽然 users.role 也是 STAFF，但 BookingService 要求 staff.role 含 receptionist 才能看前台订单，所以只有 Receptionist 能进前台办理入住/退房。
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
-- 【第 12 组：users 用户账号（30 行，id 1~30）】password 列全部是初始密码的 BCrypt 哈希（$2a$10$ 开头、约 60 字符），不是明文；本注释不抄录哈希值，也不写任何密码。status 全是 ACTIVE。
-- id 1 admin@luxury.com（Akshaya Sanchith）：ADMIN 管理员，带手机号和 Unsplash 头像；后台所有管理功能用它登录。
-- id 2 staff@luxury.com（Vimalarajan Rajini）：STAFF 演示员工，staff 表第 25 行就是他的档案（酒店 1 前台），用于演示前台办理入住/退房。
-- id 3 customer@luxury.com（Khaviya Harislan）：CUSTOMER 演示顾客，带手机号和头像；订单 1、3~7 属于他，通知里的 Customer Khaviya Harislan 就是他；updated_at 2026-12-09 晚于 created_at，说明演示中改过资料。
-- id 4 jasmitha@example.com（Jasmitha Harislan）：CUSTOMER 演示顾客，订单 2 属于他，也是评价 2 的作者。
-- id 5~28（lydia@resorts.com ~ chatura@resorts.com）：24 个 STAFF 账号，与 staff 表 id 1~24 的邮箱逐行对应（users 5 ↔ staff 1，users 6 ↔ staff 2……users 28 ↔ staff 24）；phone、profile_image 为 NULL，created_at 在 2026-12-06 03:03:46~49 按 id 顺序生成。
-- id 29 chenruiden@gmail.com、id 30 3204559698@qq.com：两位都叫「梓豪 张」、手机号相同，是同一人用不同邮箱注册的两个 CUSTOMER 账号；phone 没有唯一约束所以允许重复，email 有唯一约束所以必须是两个邮箱。订单 8~11 属于 id 30。
-- 注意 users.role（ADMIN/CUSTOMER/STAFF）才是系统权限角色，和 staff.role 岗位名称不是一回事；seed 里没有任何 INACTIVE 账号，也没有被管理员停用的示例。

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
-- 【脚本收尾】以下 8 行是导出工具用来恢复会话设置（时区、SQL_MODE、外键检查、字符集、排序规则、MariaDB 提示级别），与开头的 SET 成对出现；
-- SchemaInitializer 会把 /*! 和 /*M! 开头的行整行丢掉，由它自己恢复 FOREIGN_KEY_CHECKS=1。
-- 至此 436 条 INSERT 结束；favorites 表没有种子行，所以新库启动后「我的收藏」是空的，用户第一次点爱心才会产生 favorite_id=4 起的记录。
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*M!100616 SET NOTE_VERBOSITY=@OLD_NOTE_VERBOSITY */;

