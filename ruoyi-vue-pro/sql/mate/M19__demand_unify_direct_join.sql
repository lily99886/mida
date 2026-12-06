-- M19：全站统一“直接参与”（先到先得，满员自动成团），下线“报名审核”
--
-- 背景：同一产品里并存两种参与方式，用户点进详情有时看到“立即参与”、
--       有时看到“报名审核中”，而且审核环节会把参与闭环断在“等发起者点通过”。
--       统一为：参与即占名额 → 满员自动成团 → 取消释放名额。
--
-- 本脚本只做数据归一，重复执行结果一致（幂等）：
--   1) 所有需求 join_mode 归一到 2（直接参与）；
--   2) 历史待审核报名（audit_status=0）统一改为已退出(3)：统一后不再有人审核它们，
--      留着会让双方永远卡在“审核中”；这些人可以重新点“立即参与”占名额；
--   3) 已通过的报名（audit_status=1）保持不变，按“发起者 + 已通过人数”重算
--      joined_count，保证进度条、剩余名额、参与者名单三者口径一致。

-- 1) 参与方式归一
UPDATE `mate_demand`
SET `join_mode` = 2
WHERE `join_mode` <> 2;

-- 2) 待审核报名转为已退出（3），释放“审核中”的死结
UPDATE `mate_signup`
SET `audit_status` = 3
WHERE `audit_status` = 0;

-- 3) 重算已参与人数：发起者本人算 1，其余按已通过的报名数累加
UPDATE `mate_demand` d
SET d.`joined_count` = LEAST(
    1 + (
      SELECT COUNT(*) FROM `mate_signup` s
      WHERE s.`demand_id` = d.`demand_id`
        AND s.`audit_status` = 1
        AND s.`deleted` = b'0'
    ),
    d.`need_count`
)
WHERE d.`deleted` = b'0';
