-- 在 JSP 主站的现有数据库中执行。仅补房态来源列，可重复执行。
-- 默认启动会自动完成此升级。关闭自动初始化或应用账号无 ALTER 权限时才需手动执行。
SET @hotel_has_status_source = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'rooms'
      AND column_name = 'room_status_source'
);
SET @hotel_status_ddl = IF(
    @hotel_has_status_source = 0,
    'ALTER TABLE rooms ADD COLUMN room_status_source ENUM(''AUTO'',''ADMIN'',''STAFF'') NOT NULL DEFAULT ''AUTO''',
    'SELECT ''room_status_source already exists'' AS result'
);
PREPARE hotel_add_status_source FROM @hotel_status_ddl;
EXECUTE hotel_add_status_source;
DEALLOCATE PREPARE hotel_add_status_source;
