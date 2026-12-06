package cn.iocoder.yudao.module.mate.enums;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;

/**
 * Mate 模块错误码常量。
 * 码值遵循《接口与测试速查.md》统一错误码表，跨模块共用。
 */
public interface ErrorCodeConstants {

    // ========== 通用 1001-1004 ==========
    ErrorCode PARAM_INVALID = new ErrorCode(1001, "参数校验失败");
    ErrorCode UNAUTHORIZED = new ErrorCode(1002, "未登录或登录已过期");
    ErrorCode AUTH_LEVEL_INSUFFICIENT = new ErrorCode(1003, "认证等级不足");
    ErrorCode RESOURCE_OWNER_MISMATCH = new ErrorCode(1004, "权限不足或资源归属不符");

    // ========== 幂等 / 状态 2001-2002 ==========
    ErrorCode IDEMPOTENT_DUPLICATE = new ErrorCode(2001, "重复请求，已返回首次结果");
    ErrorCode RESOURCE_STATUS_INVALID = new ErrorCode(2002, "资源状态不允许当前操作");

    // ========== 资金 / 风控 3001-3003 ==========
    ErrorCode BALANCE_INSUFFICIENT = new ErrorCode(3001, "余额不足");
    ErrorCode QUOTA_EXCEEDED = new ErrorCode(3002, "超出限额或频次限制");
    ErrorCode RISK_BLOCKED = new ErrorCode(3003, "风控拦截");

    // ========== 内容 4001 ==========
    ErrorCode CONTENT_AUDIT_HIT = new ErrorCode(4001, "内容命中审核规则");

    // ========== 支付 5001-5005 ==========
    ErrorCode PAY_SIGN_INVALID = new ErrorCode(5001, "支付回调验签失败");
    ErrorCode PAY_PASSWORD_NOT_SET = new ErrorCode(5002, "请先设置支付密码");
    ErrorCode PAY_PASSWORD_INVALID = new ErrorCode(5003, "支付密码错误");
    ErrorCode PAY_ORDER_EXPIRED = new ErrorCode(5004, "订单已超时关闭，请重新下单");
    ErrorCode PAY_ORDER_PAID = new ErrorCode(5005, "订单已支付，请勿重复支付");
    ErrorCode PAY_PASSWORD_FROZEN = new ErrorCode(5006, "支付密码连续错误 5 次，账号已冻结支付功能 1 小时");
    ErrorCode PAY_AUTH_REQUIRED = new ErrorCode(5007, "请先完成实名认证后再使用支付功能");

    // ========== M1 认证 ==========
    ErrorCode AUTH_USER_NOT_EXISTS = new ErrorCode(1001001, "用户不存在");
    ErrorCode AUTH_SMS_CODE_INVALID = new ErrorCode(1001002, "验证码错误或已过期");
    ErrorCode AUTH_PHONE_REGISTERED = new ErrorCode(1001003, "手机号已注册");
    ErrorCode AUTH_REPORT_NO_BOUND = new ErrorCode(2002001, "该学籍报告编号已绑定其他账号");
    ErrorCode AUTH_RECORD_NOT_EXISTS = new ErrorCode(1001004, "认证记录不存在");
    ErrorCode AUTH_EMAIL_NOT_BOUND = new ErrorCode(1001005, "该QQ邮箱尚未绑定手机号，请先绑定");
    ErrorCode AUTH_EMAIL_ALREADY_BOUND = new ErrorCode(1001006, "该QQ邮箱已绑定其他账号");
    ErrorCode AUTH_EMAIL_SEND_FAILED = new ErrorCode(1001007, "验证码邮件发送失败，请稍后重试");
    ErrorCode AUTH_MAIL_NOT_CONFIGURED = new ErrorCode(1001008, "邮件服务未配置，请联系管理员");
    ErrorCode AUTH_PASSWORD_INVALID = new ErrorCode(1001009, "手机号或密码错误");
    ErrorCode AUTH_PASSWORD_NOT_SET = new ErrorCode(1001010, "该账号未设置登录密码，请先用验证码登录");
    ErrorCode AUTH_IDENTITY_CHANGE_PENDING = new ErrorCode(1001011, "实名变更正在审核中，请等待审核结果");
    ErrorCode AUTH_CERT_PENDING = new ErrorCode(1001012, "认证正在审核中，请等待审核结果");

    // ========== M2 匹配 ==========
    ErrorCode DEMAND_NOT_EXISTS = new ErrorCode(1002001, "搭子需求单不存在");
    ErrorCode DEMAND_STATUS_INVALID = new ErrorCode(2002002, "需求单状态不允许当前操作");
    ErrorCode DEMAND_FULL = new ErrorCode(2002003, "需求单已满员");
    ErrorCode SIGNUP_DUPLICATE = new ErrorCode(2002004, "请勿重复报名");
    ErrorCode SIGNUP_NOT_EXISTS = new ErrorCode(1002002, "报名记录不存在");
    ErrorCode DEMAND_JOIN_SELF = new ErrorCode(2002005, "不能参与自己发起的需求");
    ErrorCode DEMAND_JOIN_EXPIRED = new ErrorCode(2002006, "已过开始时间，无法参与");
    ErrorCode MATCH_QUOTA_EXCEEDED = new ErrorCode(3002001, "今日滑动次数已用尽");

    // ========== M6 风控 ==========
    ErrorCode IM_SESSION_NOT_EXISTS = new ErrorCode(1003001, "会话不存在或已解散");
    ErrorCode IM_NOT_GROUP = new ErrorCode(2003001, "该会话不是群聊，不支持此操作");
    ErrorCode IM_GROUP_NAME_INVALID = new ErrorCode(2003002, "群名称需为 2-20 个字");
    ErrorCode REPORT_NOT_EXISTS = new ErrorCode(1006001, "举报工单不存在");
    ErrorCode REPORT_TARGET_NOT_EXISTS = new ErrorCode(1006002, "举报目标不存在");
    ErrorCode FILE_INVALID = new ErrorCode(1006003, "文件不合法：仅支持 jpg/png/gif/webp，且单张不超过 5MB");

    // ========== 统一审批 1008001-1008003 ==========
    ErrorCode AUDIT_TASK_NOT_EXISTS = new ErrorCode(1008001, "审批单不存在");
    ErrorCode AUDIT_REASON_REQUIRED = new ErrorCode(1008002, "驳回时必须填写驳回原因");
    ErrorCode AUDIT_BIZ_TYPE_INVALID = new ErrorCode(1008003, "不支持的审批业务类型");
}
