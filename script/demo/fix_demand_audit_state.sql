-- 需求审核状态统一（一次性数据修复，演示/联调环境用）
--
-- 背景：M17 之前发布的需求没有审批台账，状态也可能停在 1审核中。
-- 本脚本把"改造前就存在、且没有审批台账"的需求统一归为"管理员已审核通过"：
--   1) status 0草稿 / 1审核中 → 2招募中（已通过，可在广场展示）
--   2) 补一条 status=1 已通过的审批台账，"我的申请"与管理台口径一致
--
-- 幂等：UPDATE 带 WHERE status IN (0,1)，重复执行不会再改任何行；
--       INSERT IGNORE 依赖 audit_task 的 (biz_type, biz_id) 唯一键。
-- 注意：只处理"没有审批台账"的历史行；新发布的需求一定带待审批台账，不会被误放行。
USE mida_fresh;

UPDATE `mate_demand` d
SET d.`status` = 2
WHERE d.`deleted` = b'0'
  AND d.`status` IN (0, 1)
  AND NOT EXISTS (
    SELECT 1 FROM `audit_task` t
    WHERE t.`biz_type` = 'demand' AND t.`biz_id` = d.`demand_id`
  );

INSERT IGNORE INTO `audit_task`
  (`id`, `biz_type`, `biz_id`, `applicant_id`, `title`, `detail`, `status`,
   `reject_reason`, `audit_time`, `auditor_id`, `auditor_name`, `submit_count`,
   `creator`, `create_time`, `updater`, `update_time`, `deleted`)
SELECT 900000000000000000 + (d.`demand_id` % 1000000000000000000),
       'demand', d.`demand_id`, d.`publisher_id`,
       CONCAT('需求：', LEFT(d.`title`, 70)),
       LEFT(CONCAT(d.`activity_type`, ' · ', d.`location_name`, ' · ',
                   IFNULL(d.`need_count`, 0), '人'), 500),
       1, NULL, d.`create_time`, NULL, '存量数据（视同已审核通过）', 1,
       '1', d.`create_time`, '1', d.`create_time`, b'0'
FROM `mate_demand` d
WHERE d.`deleted` = b'0'
  AND d.`status` IN (2, 3, 4, 5);
