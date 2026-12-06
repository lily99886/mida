-- M16：二手订单发货信息 + 物流进度
--
-- 为什么需要：
--   原来"卖家发货"只是一个 POST 就把状态从 1 改 5，既没有物流公司/运单号，
--   也没有任何进度节点，买卖双方都只能看到"已发货/待收货"一句话：
--     · 卖家点"去发货"没有可填的东西，发完也不知道买家看没看到；
--     · 买家只能干等，看不到"运输中/已签收"这类过程信息；
--     · 付款、发货、收货三件事对对方都没有任何提醒（IM 里也不会有会话），
--       所以"买家买完了、卖家毫不知情"就变成了必然结果。
--   这张表和下面几个字段把"发了什么快递/什么时候发的/走到哪一步"固化下来。
--
-- 约定：
--   goods_order_track 每个 (order_id, node) 只落一行，重复发货/重复确认不会产生重复节点；
--   node 只增不改：10待发货 20已发货 30运输中 40已签收 50交易完成 60已取消；
--   goods_order.shipped_at / received_at 是给列表和详情直接读的冗余列，事实来源仍是轨迹表。

CREATE TABLE IF NOT EXISTS `goods_order_track` (
  `track_id`    BIGINT       NOT NULL COMMENT '雪花主键',
  `order_id`    BIGINT       NOT NULL COMMENT '订单主键',
  `order_no`    VARCHAR(32)  NOT NULL COMMENT '订单号',
  `node`        TINYINT      NOT NULL COMMENT '10待发货 20已发货 30运输中 40已签收 50交易完成 60已取消',
  `title`       VARCHAR(32)  NOT NULL COMMENT '节点标题',
  `content`     VARCHAR(255) NULL COMMENT '节点说明（物流公司/运单号/交付方式等）',
  `happen_time` DATETIME     NOT NULL COMMENT '节点发生时间',
  `creator`     VARCHAR(64)  NULL DEFAULT '' COMMENT '创建者',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updater`     VARCHAR(64)  NULL DEFAULT '' COMMENT '更新者',
  `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     BIT(1)       NOT NULL DEFAULT b'0' COMMENT '逻辑删除',
  PRIMARY KEY (`track_id`),
  UNIQUE KEY `uk_order_node` (`order_id`, `node`),
  KEY `idx_order` (`order_id`, `happen_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '二手订单物流轨迹';

-- 发货信息：1快递（必填物流公司+运单号）/ 2面交（无需单号）
SET @has_delivery_type := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'goods_order' AND COLUMN_NAME = 'delivery_type'
);
SET @ddl := IF(@has_delivery_type = 0,
  'ALTER TABLE `goods_order` ADD COLUMN `delivery_type` TINYINT NULL COMMENT ''1快递 2面交'' AFTER `paid_at`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_ship_company := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'goods_order' AND COLUMN_NAME = 'ship_company'
);
SET @ddl := IF(@has_ship_company = 0,
  'ALTER TABLE `goods_order` ADD COLUMN `ship_company` VARCHAR(32) NULL COMMENT ''物流公司'' AFTER `delivery_type`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_tracking_no := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'goods_order' AND COLUMN_NAME = 'tracking_no'
);
SET @ddl := IF(@has_tracking_no = 0,
  'ALTER TABLE `goods_order` ADD COLUMN `tracking_no` VARCHAR(64) NULL COMMENT ''运单号'' AFTER `ship_company`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_shipped_at := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'goods_order' AND COLUMN_NAME = 'shipped_at'
);
SET @ddl := IF(@has_shipped_at = 0,
  'ALTER TABLE `goods_order` ADD COLUMN `shipped_at` DATETIME NULL COMMENT ''发货时间'' AFTER `tracking_no`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_received_at := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'goods_order' AND COLUMN_NAME = 'received_at'
);
SET @ddl := IF(@has_received_at = 0,
  'ALTER TABLE `goods_order` ADD COLUMN `received_at` DATETIME NULL COMMENT ''收货时间'' AFTER `shipped_at`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 存量已支付但没发货的订单补一条「待发货」节点，保证详情页进度条不是空的。
-- 用 INSERT IGNORE 依赖 uk_order_node 幂等，重复执行不会重复插入。
INSERT IGNORE INTO `goods_order_track` (`track_id`, `order_id`, `order_no`, `node`, `title`, `content`, `happen_time`)
SELECT
  -- 轨迹主键按 order_id 偏移生成，避免与雪花订单号冲突且重跑结果稳定
  `order_id` + 7919,
  `order_id`,
  `order_no`,
  10,
  '待发货',
  '买家已付款，等待卖家发货',
  IFNULL(`paid_at`, `create_time`)
FROM `goods_order`
WHERE `status` = 1 AND `deleted` = b'0';
