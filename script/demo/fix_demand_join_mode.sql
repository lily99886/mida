-- 存量“拼单/团购”需求的数据回填（可重复执行）
-- 结构变更在 sql/mate/M18__demand_join_mode.sql，这里只做数据归位：
-- 1) 拼单类需求改为直接参与，避免发起者逐个人工审核；
-- 2) 历史“待审核”报名视为已参与；
-- 3) 按实际参与人重算人数并让已满员的单子回到“已成团”。

UPDATE `mate_demand`
SET `join_mode` = 2
WHERE `activity_type` = '拼单' AND `join_mode` = 1;

UPDATE `mate_signup` s
  JOIN `mate_demand` d ON d.demand_id = s.demand_id
SET s.audit_status = 1
WHERE d.join_mode = 2 AND s.audit_status = 0 AND s.deleted = b'0';

UPDATE `mate_demand` d
SET d.joined_count = LEAST(d.need_count,
      1 + (SELECT c FROM (
        SELECT COUNT(*) AS c FROM `mate_signup` s
        WHERE s.demand_id = d.demand_id AND s.audit_status = 1 AND s.deleted = b'0'
      ) t))
WHERE d.join_mode = 2 AND d.status IN (2, 3);

UPDATE `mate_demand`
SET `status` = 3
WHERE `join_mode` = 2 AND `status` = 2 AND `joined_count` >= `need_count`;
