-- M15：统一审批单（闲置发布 / 实名认证 / 举报）
--
-- 为什么需要：
--   三块业务以前各用各的状态位：goods_item.status 只有在售/锁定/售出/下架，
--   auth_record.verify_result 是 1通过/2不通过/3待人工，risk_report.status 是
--   0待受理/1处理中/2已处置/3已驳回。彼此编码不同，导致
--     · 发布闲置后立刻对外可见，没有"待审批 → 通过才展示"这一步；
--     · 实名第一次提交直接 PASS，审批形同虚设；
--     · 举报"处置"没有驳回原因，用户看不到自己被驳回的理由；
--     · 每个后台页面各写一套审核按钮，谁都没记录审批时间。
--   这张表把"审批状态 / 审批时间 / 审批人 / 驳回原因"收在一处，
--   三种业务共用同一套 0待审批 → 1已通过 / 2已驳回 和 2已驳回 → 0待审批（重提）流转。
--
-- 约定：
--   biz_type goods / auth / report；biz_id 指向各自业务表主键；
--   (biz_type, biz_id) 唯一，重提是复用同一行而不是新建，避免同一份申请出现多条待审。
--   goods_item.audit_status 是给列表查询用的冗余副本（每次审批和业务表同事务更新），
--   不参与状态判断，唯一事实来源仍是本表 status。

CREATE TABLE IF NOT EXISTS `audit_task` (
  `id`            BIGINT       NOT NULL COMMENT '雪花主键',
  `biz_type`      VARCHAR(16)  NOT NULL COMMENT '业务类型：goods/auth/report',
  `biz_id`        BIGINT       NOT NULL COMMENT '业务主键：goods_id/record_id/report_id',
  `applicant_id`  BIGINT       NOT NULL COMMENT '申请人用户编号',
  `title`         VARCHAR(80)  NOT NULL DEFAULT '' COMMENT '审批台展示标题',
  `detail`        VARCHAR(512) NULL COMMENT '审批台展示摘要（已脱敏，不含证件原件）',
  `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '0待审批 1已通过 2已驳回',
  `reject_reason` VARCHAR(255) NULL COMMENT '驳回原因（驳回必填，重提后清空）',
  `audit_time`    DATETIME     NULL COMMENT '审批时间',
  `auditor_id`    BIGINT       NULL COMMENT '审批人用户编号（后台账号）',
  `auditor_name`  VARCHAR(64)  NULL DEFAULT '' COMMENT '审批人名称快照',
  `submit_count`  INT          NOT NULL DEFAULT 1 COMMENT '提交次数（驳回后重提 +1）',
  `creator`       VARCHAR(64)  NULL DEFAULT '' COMMENT '创建者',
  `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  `updater`       VARCHAR(64)  NULL DEFAULT '' COMMENT '更新者',
  `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`       BIT(1)       NOT NULL DEFAULT b'0' COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_biz` (`biz_type`, `biz_id`),
  KEY `idx_applicant` (`applicant_id`, `id`),
  KEY `idx_status` (`status`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='统一审批单';

-- 存量商品都已在售，默认 1（已通过），避免上线瞬间老商品全部消失；
-- 新发布由服务层显式写 0（待审批）。
SET @has_audit_status := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'goods_item' AND COLUMN_NAME = 'audit_status'
);
SET @ddl := IF(@has_audit_status = 0,
  'ALTER TABLE `goods_item` ADD COLUMN `audit_status` TINYINT NOT NULL DEFAULT 1 COMMENT ''0待审批1已通过2已驳回（列表可见性副本）'' AFTER `status`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 后台权限点：闲置审核。与 M13 同一套隐藏父目录，type=3 只做权限不显示菜单。
SET @mate_parent := (SELECT `id` FROM `system_menu`
                     WHERE `name` = '觅搭业务权限' AND `deleted` = b'0' ORDER BY `id` LIMIT 1);

SET @p := (SELECT `id` FROM `system_menu` WHERE `permission` = 'mate:goods:query' AND `deleted` = b'0' LIMIT 1);
INSERT IGNORE INTO `system_menu`
  (`name`, `permission`, `type`, `sort`, `parent_id`, `path`, `icon`, `component`, `component_name`,
   `status`, `visible`, `keep_alive`, `always_show`, `creator`, `create_time`, `updater`, `update_time`, `deleted`)
SELECT '闲置-审核队列', 'mate:goods:query', 3, 11, @mate_parent, '', '', '', '', 0, b'0', b'0', b'0', '1', NOW(), '1', NOW(), b'0'
FROM DUAL
WHERE @p IS NULL AND @mate_parent IS NOT NULL;

SET @p := (SELECT `id` FROM `system_menu` WHERE `permission` = 'mate:goods:review' AND `deleted` = b'0' LIMIT 1);
INSERT IGNORE INTO `system_menu`
  (`name`, `permission`, `type`, `sort`, `parent_id`, `path`, `icon`, `component`, `component_name`,
   `status`, `visible`, `keep_alive`, `always_show`, `creator`, `create_time`, `updater`, `update_time`, `deleted`)
SELECT '闲置-审批发布', 'mate:goods:review', 3, 12, @mate_parent, '', '', '', '', 0, b'0', b'0', b'0', '1', NOW(), '1', NOW(), b'0'
FROM DUAL
WHERE @p IS NULL AND @mate_parent IS NOT NULL;
