-- M17：需求发布接入统一审批（驳回原因 + 存量审批台账）
--
-- 为什么需要：
--   M15 把闲置/实名/举报收进了 audit_task，需求却还停在自己的一套状态里：
--     · 后台只能"通过/驳回"，驳回直接把需求置为已关闭，发起者看不到原因，
--       也不知道该改哪里 —— 页面只剩一句"需求不存在或已下架"；
--     · 需求没有审批台账，"我的申请"里永远查不到自己发的需求；
--     · 存量需求更尴尬：一旦有人重新触发审核，approveByBiz 会报"审批单不存在"。
--   这次把需求也纳入同一套 0待审批 → 1已通过 / 2已驳回 口径，并补一条原因列。
--
-- 约定：
--   mate_demand.status 仍是业务状态机（1审核中 / 2招募中 / 7已驳回 / 6已关闭），
--   audit_task 是审批台账，(biz_type='demand', biz_id=demand_id) 唯一；
--   两者在同一个事务里更新，前端详情/广场/我的申请读到的口径始终一致。
--
-- 存量数据：
--   现有需求都已经是 2招募中 / 3已成团 / 4进行中 / 5已结束（即"管理员已审核通过"），
--   不需要改写 status；这里只为它们补一条"已通过"的台账，
--   让管理台不再把它们当成待审核、也让"我的申请"能看到历史。
--   状态仍是 1审核中的历史数据，发起者在详情页点"修改重提"即可重新走一遍审核。

-- 驳回原因：只有 REJECTED(7) 时有值，修改重提后由服务层清空
SET @has_reject_reason := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mate_demand' AND COLUMN_NAME = 'reject_reason'
);
SET @ddl := IF(@has_reject_reason = 0,
  'ALTER TABLE `mate_demand` ADD COLUMN `reject_reason` VARCHAR(255) NULL COMMENT ''管理员驳回原因（仅已驳回有值，重提后清空）'' AFTER `status`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 存量需求补"已通过"台账。
-- id 用 9e17 段：雪花主键都在 2.1e18 以上，不会和业务侧生成的审批单撞号；
-- 同一 demand_id 每次都算出同一个 id，(biz_type,biz_id) 唯一键再兜一层，重放安全。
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
