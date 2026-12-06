-- 二手联调种子：不同发布者（含 A 的搭子与非搭子），用来验证
--   1) 未加搭子：只能从闲置详情「聊一聊」发起，聊天页显示「陌生人会话」；
--   2) 已加搭子：再次从闲置进入不显示陌生人，且复用同一条单聊会话。
-- 依赖 seed_nearby_users.sql（2129460000000000101~109 这批演示用户）。
-- 执行：mysql -h127.0.0.1 -P3399 -uroot mida_fresh < script/demo/seed_market_items.sql

INSERT INTO goods_item (goods_id, seller_id, title, category, item_condition, city_code,
                        price, original_price, description, images, status, view_count,
                        version, creator, create_time, updater, update_time, deleted)
VALUES
  -- 许清和（A 的搭子）：验证"已加搭子从闲置进来不应显示陌生人"
  (2129459999999999001, 2129460000000000105, '宿舍护眼台灯，三档调光', '生活', '九成新', '513401',
   15.00, 49.00, 'USB 供电，三档色温，晚上自习够用。搬宿舍带不走，西昌学院校内自提。',
   JSON_ARRAY(), 0, 30, 0, 'seed', NOW(), 'seed', NOW(), b'0'),
  -- 周予安（非搭子）：验证"未加好友只能从闲置聊，且显示陌生人"
  (2129459999999999002, 2129460000000000103, '富士拍立得相机，含 10 张相纸', '数码', '七成新', '510100',
   260.00, 599.00, '毕业出，成色七成新，快门正常，附 10 张相纸。成都市区可当面试机。',
   JSON_ARRAY(), 0, 121, 0, 'seed', NOW(), 'seed', NOW(), b'0'),
  -- 江屿（非搭子，同城）
  (2129459999999999003, 2129460000000000106, '九成新山地自行车，通勤代步', '运动', '九成新', '513401',
   320.00, 899.00, '骑了半年，链条刚上过油，送车锁。西昌学院南校区自提。',
   JSON_ARRAY(), 0, 86, 0, 'seed', NOW(), 'seed', NOW(), b'0')
ON DUPLICATE KEY UPDATE
  title = VALUES(title), price = VALUES(price), seller_id = VALUES(seller_id),
  status = 0, deleted = b'0';
