-- M18：需求支持“直接参与拼单/团购”（先到先得，满员自动成团）
-- join_mode：1 = 报名审核（发起者逐个通过，原有行为，默认）
--            2 = 直接参与（校验资格与名额后立即占位，满员自动成团）
-- 存量“拼单”类需求的数据回填放在 script/demo/fix_demand_join_mode.sql（迁移只做结构变更）。

SET @has_join_mode := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mate_demand' AND COLUMN_NAME = 'join_mode'
);
SET @ddl := IF(@has_join_mode = 0,
  'ALTER TABLE `mate_demand` ADD COLUMN `join_mode` TINYINT NOT NULL DEFAULT 1 COMMENT ''1报名审核 2直接参与拼单'' AFTER `fee_mode`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
