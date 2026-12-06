-- 演示环境：把全部 C 端用户的支付密码统一成 111111
--
-- 背景：演示库里的 mate 支付密码是 sha256(userId + ':' + raw + ':mida-pay-v1')，
-- 与后端 AuthServiceImpl.hashPayPassword 完全一致。历史上这条数据被测试脚本
-- 写成了短信验证码 123456 的哈希，于是用户输入自己设置的 111111 时，所有真后端
-- 支付（增值/会员/二手/充值/转账/分账）都会返回 5003「支付密码错误」。
--
-- 用法（演示/本地库，勿在生产执行）：
--   mysql -h127.0.0.1 -P3399 -uroot mida_fresh < script/demo/sync_pay_password.sql
--
-- 重复执行安全：只会把哈希重写成 111111，不会产生重复行。
-- MySQL 的 SHA2(..., 256) 与 Java DigestUtil.sha256Hex 都是小写十六进制，可直接比对。

UPDATE sys_user
SET pay_password = SHA2(CONCAT(user_id, ':111111:mida-pay-v1'), 256),
    pay_password_updated_at = NOW()
WHERE deleted = b'0';

-- 自检：这条应该和 Java 侧 hashPayPassword(userId, '111111') 的输出一致
SELECT user_id,
       nickname,
       pay_password,
       SHA2(CONCAT(user_id, ':111111:mida-pay-v1'), 256) AS expected
FROM sys_user
WHERE deleted = b'0'
ORDER BY user_id
LIMIT 5;
