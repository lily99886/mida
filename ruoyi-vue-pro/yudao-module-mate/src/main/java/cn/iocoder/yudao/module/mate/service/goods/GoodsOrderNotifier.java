package cn.iocoder.yudao.module.mate.service.goods;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.mate.enums.im.ImContentTypeEnum;
import cn.iocoder.yudao.module.mate.service.im.ImMessageService;
import cn.iocoder.yudao.module.mate.service.im.ImSessionService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;

/**
 * 二手订单事件通知：把"买家付款 / 卖家发货 / 买家收货"以聊天消息的形式投给对方。
 *
 * 为什么走 IM 而不是新造一张站内信表：
 *   C 端唯一的"消息"入口就是会话列表（/sessions），红点、未读数、置顶都在这套里现成可用；
 *   新造一张通知表等于让用户去第二个地方看，反而更容易漏。
 *
 * 两条硬约束：
 *   1. 必须在业务事务提交之后再发——否则订单回滚了，消息却已经发出去，产生"假通知"；
 *   2. 通知失败绝不能让订单失败——对方拉黑了、会话被归档、敏感词拦截都可能抛异常，
 *      这里全部吞掉并打日志，订单状态才是事实来源。
 */
@Slf4j
@Service
public class GoodsOrderNotifier {

    @Resource
    private ImSessionService sessionService;
    @Resource
    private ImMessageService messageService;

    /**
     * 订单事件通知。
     *
     * @param actorId     以谁的身份发出（付款是买家、发货是卖家），必须是订单参与者，
     *                    否则卡片/消息的归属校验会拒绝
     * @param receiverId  接收方
     * @param content     消息文案（站内会话里直接展示，也是列表页的预览文案）
     * @param clientMsgId 幂等键：同一订单同一事件重复触发只落一条
     */
    public void notifyEvent(Long actorId, Long receiverId, String content, String clientMsgId) {
        if (actorId == null || receiverId == null || Objects.equals(actorId, receiverId)
                || StrUtil.isBlank(content) || StrUtil.isBlank(clientMsgId)) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doNotify(actorId, receiverId, content, clientMsgId);
                }
            });
            return;
        }
        doNotify(actorId, receiverId, content, clientMsgId);
    }

    private void doNotify(Long actorId, Long receiverId, String content, String clientMsgId) {
        try {
            Long sessionId = sessionService.getOrCreateSingleSession(actorId, receiverId);
            messageService.send(actorId, new ImMessageService.SendCmd(sessionId,
                    ImContentTypeEnum.TEXT.getType(), content, null, null, clientMsgId));
        } catch (Exception ex) {
            // 拉黑、会话归档、敏感词等都不该影响交易本身，记日志即可
            log.warn("[doNotify][actor({}) -> receiver({}) 订单通知发送失败：{}]",
                    actorId, receiverId, ex.getMessage());
        }
    }
}
