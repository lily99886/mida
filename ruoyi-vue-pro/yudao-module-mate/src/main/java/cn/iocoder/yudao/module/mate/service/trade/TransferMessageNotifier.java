package cn.iocoder.yudao.module.mate.service.trade;

import cn.iocoder.yudao.module.mate.enums.im.ImCardTypeEnum;
import cn.iocoder.yudao.module.mate.enums.im.ImContentTypeEnum;
import cn.iocoder.yudao.module.mate.service.im.ImMessageService;
import cn.iocoder.yudao.module.mate.service.im.ImSessionService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * M4 → M3 转账同步消息：转账成功后必须在聊天里留一条转账卡片。
 * 否则收款方只看到余额变了，不知道钱是谁转的、哪一笔，也无从点开确认。
 *
 * <p>两条硬约束：</p>
 * <ol>
 *   <li>只在转账事务<b>提交后</b>执行（由 {@link TransferServiceImpl} 注册 afterCommit）：
 *       消息只是通知，被拉黑、会话已删除、内容审核命中、推送到不了等任何失败，
 *       都不能反过来连累已经完成的资金动作；</li>
 *   <li>{@code clientMsgId = "transfer:" + transferNo} 与转账单号一一对应，
 *       接口重试、幂等重放、补发都只会落一条消息（uk_session_client 兜底），
 *       不会出现"同一笔转账刷出两条卡片"。</li>
 * </ol>
 *
 * <p>卡片本身只存 cardType + bizNo，金额与状态由 {@code GET /cards/2/{transferNo}}
 * 实时查转账单渲染，客户端无法伪造金额。</p>
 */
@Slf4j
@Component
public class TransferMessageNotifier {

    /** 同一笔转账只允许一条消息：前缀 + transferNo 长度可控，且 < im_message.client_msg_id 上限 64 */
    private static final String CLIENT_MSG_PREFIX = "transfer:";

    @Resource
    private ImMessageService messageService;
    @Resource
    private ImSessionService sessionService;

    /**
     * 转账创建成功（含待到账）后同步一条转账卡片消息。
     * 发送者记为付款方，这样对方会话列表显示"我：转账"之外的正常未读红点。
     */
    public void notifyCreated(Long payerId, Long payeeId, Long sessionId, String transferNo) {
        try {
            Long targetSessionId = resolveSessionId(payerId, payeeId, sessionId);
            if (targetSessionId == null) {
                log.warn("[notifyCreated][transferNo({}) 无可用会话，跳过转账卡片]", transferNo);
                return;
            }
            messageService.send(payerId, new ImMessageService.SendCmd(targetSessionId,
                    ImContentTypeEnum.CARD.getType(), null, ImCardTypeEnum.TRANSFER.getType(),
                    transferNo, CLIENT_MSG_PREFIX + transferNo));
        } catch (RuntimeException ex) {
            // 资金已成功落账，消息属于增强能力：这里必须吞掉，避免把已完成的转账变成"看起来失败"
            log.warn("[notifyCreated][transferNo({}) payer({}) 转账卡片发送失败]", transferNo, payerId, ex);
        }
    }

    /**
     * 供转账接口同步返回用：afterCommit 才发消息，但会话 ID 得在接口返回前就知道，
     * 否则前端从好友列表转账后拿不到会话、点不了"返回聊天"。
     * 只在请求没带 sessionId 时调用，内部就是两人单聊的 getOrCreate。
     */
    public Long resolveSingleSessionIdSafely(Long payerId, Long payeeId) {
        try {
            return sessionService.getOrCreateSingleSession(payerId, payeeId);
        } catch (RuntimeException ex) {
            log.warn("[resolveSingleSessionIdSafely][payer({}) payee({}) 解析会话失败]", payerId, payeeId, ex);
            return null;
        }
    }

    /**
     * 会话 ID 优先用转账请求带来的（聊天页内转账）；
     * 从好友列表/钱包直接转账时前端没有会话上下文，回落为两人单聊会话，
     * 保证收款方一定能收到提示，而不是"钱到了但消息列表静悄悄"。
     */
    private Long resolveSessionId(Long payerId, Long payeeId, Long sessionId) {
        if (sessionId != null) {
            return sessionId;
        }
        return sessionService.getOrCreateSingleSession(payerId, payeeId);
    }
}
