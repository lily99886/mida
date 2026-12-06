package cn.iocoder.yudao.module.mate.service.trade;

import cn.iocoder.yudao.module.mate.framework.web.CursorPage;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * M4 转账 Service。
 * 准入顺序固定：①认证等级（不足 1003，且必须早于限额，满足 TC-06）②限额（3002）
 * ③风控（高风险 3003）④中风险/新关系写 delay_until 待到账 ⑤其余即时到账。
 */
public interface TransferService {

    CreateResult create(Long payerId, CreateCmd cmd, String idempotencyKey);

    CursorPage<TransferItem> list(Long userId, Integer direction, String cursor, int size);

    TransferDetail get(Long userId, String transferNo);

    /** 收款确认：待到账 → 已到账，重复确认幂等返回 2 */
    Integer receipt(Long payeeId, String transferNo);

    /** 撤销：仅待到账可撤销，重复撤销幂等返回 3 */
    Integer cancel(Long payerId, String transferNo);

    /** 定时任务入口：扫描到期单入账 */
    int settleDue();

    /** 单笔入账（CAS 防重），供定时任务与收款确认复用 */
    boolean settleOne(Long transferId);

    record CreateCmd(Long payeeId, Long sessionId, BigDecimal amount, Integer scene,
                     String payPassword, String remark) {

        /** 兼容旧调用（无支付密码）：正式流程一律走带 payPassword 的构造 */
        public CreateCmd(Long payeeId, Long sessionId, BigDecimal amount, Integer scene, String remark) {
            this(payeeId, sessionId, amount, scene, null, remark);
        }
    }

    /**
     * @param sessionId 转账卡片实际落到的会话：请求带了 sessionId 就原样返回，
     *                  从好友列表/钱包直接转账时返回自动建好的两人单聊，
     *                  前端据此才能把"返回聊天"按钮点回正确会话。
     */
    record CreateResult(String transferNo, Integer status, LocalDateTime delayUntil, Long sessionId) {
    }

    record TransferItem(Long transferId, String transferNo, Long payerId, Long payeeId, BigDecimal amount,
                        Integer scene, Integer status, Integer riskLevel, LocalDateTime delayUntil,
                        String remark, LocalDateTime createTime) {
    }

    record TransferDetail(TransferItem transfer, boolean outgoing) {
    }
}
