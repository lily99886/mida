package cn.iocoder.yudao.module.mate.service.trade;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.mate.enums.im.ImCardTypeEnum;
import cn.iocoder.yudao.module.mate.enums.im.ImContentTypeEnum;
import cn.iocoder.yudao.module.mate.service.im.ImMessageService;
import cn.iocoder.yudao.module.mate.service.im.ImSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * M4 → M3 转账同步消息。
 *
 * TM-01 带会话：按会话发卡片，clientMsgId 与单号绑定（重放不会重复落消息）
 * TM-02 不带会话：回落两人单聊，保证收款方一定有提示
 * TM-03 发送失败：不能把异常抛给已成功的资金动作
 */
@ExtendWith(MockitoExtension.class)
class TransferMessageNotifierTest {

    private static final Long PAYER = 1L;
    private static final Long PAYEE = 2L;
    private static final Long SESSION = 100L;
    private static final String TRANSFER_NO = "TABCDEF0123456789ABCDEF0";

    @Mock
    private ImMessageService messageService;
    @Mock
    private ImSessionService sessionService;

    @InjectMocks
    private TransferMessageNotifier notifier;

    @Test
    void sendsTransferCardWithDedupClientMsgId() {
        notifier.notifyCreated(PAYER, PAYEE, SESSION, TRANSFER_NO);

        ArgumentCaptor<ImMessageService.SendCmd> captor =
                ArgumentCaptor.forClass(ImMessageService.SendCmd.class);
        verify(messageService).send(eq(PAYER), captor.capture());
        ImMessageService.SendCmd cmd = captor.getValue();
        assertEquals(SESSION, cmd.sessionId());
        assertEquals(ImContentTypeEnum.CARD.getType(), cmd.contentType());
        assertEquals(ImCardTypeEnum.TRANSFER.getType(), cmd.cardType());
        assertEquals(TRANSFER_NO, cmd.bizNo());
        assertEquals("transfer:" + TRANSFER_NO, cmd.clientMsgId());
        // 有会话就不该再建会话
        verify(sessionService, never()).getOrCreateSingleSession(anyLong(), anyLong());
    }

    @Test
    void fallsBackToSingleSessionWhenSessionMissing() {
        when(sessionService.getOrCreateSingleSession(PAYER, PAYEE)).thenReturn(SESSION);

        notifier.notifyCreated(PAYER, PAYEE, null, TRANSFER_NO);

        verify(messageService).send(eq(PAYER), any());
    }

    @Test
    void sendFailureDoesNotPropagate() {
        when(messageService.send(eq(PAYER), any()))
                .thenThrow(new ServiceException(2002, "资源状态不允许当前操作"));

        assertDoesNotThrow(() -> notifier.notifyCreated(PAYER, PAYEE, SESSION, TRANSFER_NO));
    }

    @Test
    void resolveSessionFailureDoesNotPropagate() {
        when(sessionService.getOrCreateSingleSession(PAYER, PAYEE))
                .thenThrow(new ServiceException(1001, "参数不正确"));

        // 兜底建会话都失败（如对方账号异常）时，转账本身仍算成功
        assertDoesNotThrow(() -> notifier.notifyCreated(PAYER, PAYEE, null, TRANSFER_NO));
        verify(messageService, never()).send(anyLong(), any());
    }
}
