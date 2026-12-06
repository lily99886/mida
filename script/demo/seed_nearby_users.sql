-- 联调种子数据：附近的人（18 个样例用户，分布在 4 个城市）
-- 幂等：user_id 固定，重复执行只更新不报错
USE mida_fresh;

INSERT INTO sys_user
  (user_id, nickname, phone_cipher, phone_hash, avatar_url, gender, school_id, grade, auth_level, credit_score, status, deleted, create_time, update_time)
VALUES
  -- 西昌市 513401（A/B 同城，默认城市就能看到）
  (2129460000000000101, '陈星野', CONCAT('seed-', 2129460000000000101), SHA2(CONCAT('seed:', 2129460000000000101), 256), NULL, 1, 1, 3, 3, 720, 0, b'0', NOW(), NOW()),
  (2129460000000000102, '林晚',   CONCAT('seed-', 2129460000000000102), SHA2(CONCAT('seed:', 2129460000000000102), 256), NULL, 2, 1, 2, 3, 680, 0, b'0', NOW(), NOW()),
  (2129460000000000103, '周予安', CONCAT('seed-', 2129460000000000103), SHA2(CONCAT('seed:', 2129460000000000103), 256), NULL, 1, 2, 4, 2, 660, 0, b'0', NOW(), NOW()),
  (2129460000000000104, '苏禾',   CONCAT('seed-', 2129460000000000104), SHA2(CONCAT('seed:', 2129460000000000104), 256), NULL, 2, 2, 3, 3, 700, 0, b'0', NOW(), NOW()),
  (2129460000000000105, '许清和', CONCAT('seed-', 2129460000000000105), SHA2(CONCAT('seed:', 2129460000000000105), 256), NULL, 1, 3, 1, 2, 640, 0, b'0', NOW(), NOW()),
  (2129460000000000106, '江屿',   CONCAT('seed-', 2129460000000000106), SHA2(CONCAT('seed:', 2129460000000000106), 256), NULL, 1, 1, 4, 3, 750, 0, b'0', NOW(), NOW()),
  (2129460000000000107, '沈知微', CONCAT('seed-', 2129460000000000107), SHA2(CONCAT('seed:', 2129460000000000107), 256), NULL, 2, 3, 2, 2, 655, 0, b'0', NOW(), NOW()),
  (2129460000000000108, '顾南川', CONCAT('seed-', 2129460000000000108), SHA2(CONCAT('seed:', 2129460000000000108), 256), NULL, 1, 2, 3, 3, 690, 0, b'0', NOW(), NOW()),
  (2129460000000000109, '唐棠',   CONCAT('seed-', 2129460000000000109), SHA2(CONCAT('seed:', 2129460000000000109), 256), NULL, 2, 1, 2, 2, 630, 0, b'0', NOW(), NOW()),
  -- 成都市 510100
  (2129460000000000201, '白露',   CONCAT('seed-', 2129460000000000201), SHA2(CONCAT('seed:', 2129460000000000201), 256), NULL, 2, 2, 3, 3, 710, 0, b'0', NOW(), NOW()),
  (2129460000000000202, '程野',   CONCAT('seed-', 2129460000000000202), SHA2(CONCAT('seed:', 2129460000000000202), 256), NULL, 1, 1, 2, 2, 650, 0, b'0', NOW(), NOW()),
  (2129460000000000203, '夏栀',   CONCAT('seed-', 2129460000000000203), SHA2(CONCAT('seed:', 2129460000000000203), 256), NULL, 2, 3, 4, 3, 730, 0, b'0', NOW(), NOW()),
  -- 攀枝花市 510400
  (2129460000000000301, '邵一舟', CONCAT('seed-', 2129460000000000301), SHA2(CONCAT('seed:', 2129460000000000301), 256), NULL, 1, 2, 1, 2, 645, 0, b'0', NOW(), NOW()),
  (2129460000000000302, '温言',   CONCAT('seed-', 2129460000000000302), SHA2(CONCAT('seed:', 2129460000000000302), 256), NULL, 2, 1, 3, 3, 705, 0, b'0', NOW(), NOW()),
  (2129460000000000303, '谢临',   CONCAT('seed-', 2129460000000000303), SHA2(CONCAT('seed:', 2129460000000000303), 256), NULL, 1, 3, 2, 2, 660, 0, b'0', NOW(), NOW()),
  -- 米易县 510421
  (2129460000000000401, '俞乔',   CONCAT('seed-', 2129460000000000401), SHA2(CONCAT('seed:', 2129460000000000401), 256), NULL, 2, 2, 2, 3, 690, 0, b'0', NOW(), NOW()),
  (2129460000000000402, '池雨',   CONCAT('seed-', 2129460000000000402), SHA2(CONCAT('seed:', 2129460000000000402), 256), NULL, 2, 1, 4, 2, 635, 0, b'0', NOW(), NOW())
ON DUPLICATE KEY UPDATE
  nickname = VALUES(nickname), gender = VALUES(gender), school_id = VALUES(school_id),
  grade = VALUES(grade), auth_level = VALUES(auth_level), credit_score = VALUES(credit_score),
  status = 0, deleted = b'0', update_time = NOW();

-- 预置"样例用户已经喜欢了 A 和 B"：用户点「加搭子」时反查命中，
-- 立刻变成双向搭子并自动建会话，而不是只在前端留一个本地"已申请"标记。
INSERT INTO mate_like (like_id, liker_id, likee_id, action, creator, create_time, updater, update_time, deleted)
SELECT 2129470000000000000 + ROW_NUMBER() OVER (ORDER BY u.user_id, t.uid),
       u.user_id, t.uid, 1, 'seed', NOW(), 'seed', NOW(), b'0'
FROM sys_user u
JOIN (SELECT 2129436821875662849 AS uid UNION ALL SELECT 2129436994626461697) t
WHERE u.user_id BETWEEN 2129460000000000101 AND 2129460000000000402
  AND u.deleted = b'0'
  AND NOT EXISTS (
    SELECT 1 FROM mate_like l WHERE l.liker_id = u.user_id AND l.likee_id = t.uid
  );

SELECT COUNT(*) AS seed_users FROM sys_user WHERE user_id BETWEEN 2129460000000000101 AND 2129460000000000402;
SELECT COUNT(*) AS seed_likes FROM mate_like WHERE liker_id BETWEEN 2129460000000000101 AND 2129460000000000402;
