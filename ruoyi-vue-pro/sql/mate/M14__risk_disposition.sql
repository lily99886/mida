-- M14：用户处置流水
--
-- 为什么需要：
--   risk_blacklist 只存"当前还在黑名单里"的状态，解封时该行被物理删除（reportService.removeBlacklist），
--   于是管理端"点查看"看不到任何历史：谁封的、为什么封、什么时候解的，全部丢失。
--   举报工单 risk_report 也不带处理人字段，无法回溯。
--   这张表把每次封禁 / 解封 / 限制发言 / 限制交易 / 举报查实都记一条，作为不可变审计流水。
--
-- 约定：
--   action 1=账号封禁 2=解封 3=限制发言 4=限制交易 5=举报查实联动封禁
--   user_id 是被处置的用户，不是操作人；operator_id / operator_name 记录后台操作者。

CREATE TABLE IF NOT EXISTS `risk_disposition` (
  `id`            BIGINT       NOT NULL COMMENT '雪花主键',
  `user_id`       BIGINT       NOT NULL COMMENT '被处置用户编号',
  `action`        TINYINT      NOT NULL COMMENT '1封禁 2解封 3限制发言 4限制交易 5举报查实',
  `reason`        VARCHAR(255) NULL DEFAULT '' COMMENT '处置原因（管理端填写）',
  `operator_id`   BIGINT       NULL COMMENT '操作人用户编号（后台账号）',
  `operator_name` VARCHAR(64)  NULL DEFAULT '' COMMENT '操作人名称（落库时快照，避免改名后失真）',
  `creator`       VARCHAR(64)  NULL DEFAULT '' COMMENT '创建者',
  `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updater`       VARCHAR(64)  NULL DEFAULT '' COMMENT '更新者',
  `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`       BIT(1)       NOT NULL DEFAULT b'0' COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='用户处置流水（管理端审计）';
