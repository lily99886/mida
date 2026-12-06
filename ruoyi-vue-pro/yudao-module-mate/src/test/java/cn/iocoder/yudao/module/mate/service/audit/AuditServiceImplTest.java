package cn.iocoder.yudao.module.mate.service.audit;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.dal.mysql.audit.AuditTaskMapper;
import cn.iocoder.yudao.module.mate.enums.audit.AuditStatusEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 统一审批状态机单测：驳回必填原因、只有待审批能动、重提回到待审批并清原因。
 * 这三种业务共用一张审批单，任何一条规则松动都会让"审批前不生效"失效。
 */
@ExtendWith(MockitoExtension.class)
class AuditServiceImplTest {

    private static final Long BIZ_ID = 7001L;
    private static final Long APPLICANT = 4001L;
    private static final Long AUDITOR = 1L;

    @Mock
    private AuditTaskMapper auditTaskMapper;
    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RLock lock;

    @InjectMocks
    private AuditServiceImpl auditService;

    @BeforeEach
    void setUp() {
        lenient().when(redissonClient.getLock(anyString())).thenReturn(lock);
    }

    private AuditTaskDO task(int status) {
        return AuditTaskDO.builder().id(9001L).bizType("goods").bizId(BIZ_ID)
                .applicantId(APPLICANT).status(status).submitCount(1).build();
    }

    @Test
    void rejectRequiresReason() {
        ServiceException ex = assertThrows(ServiceException.class,
                () -> auditService.rejectByBiz("goods", BIZ_ID, "  ", AUDITOR, "admin"));

        assertEquals(1008002, ex.getCode());
        verify(auditTaskMapper, never()).markRejected(anyLong(), anyString(), anyLong(), anyString(), any());
    }

    @Test
    void approveOnlyFromPending() {
        when(auditTaskMapper.selectByBiz("goods", BIZ_ID)).thenReturn(task(2));
        when(auditTaskMapper.selectById(9001L)).thenReturn(task(2));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> auditService.approveByBiz("goods", BIZ_ID, AUDITOR, "admin"));

        assertEquals(2002, ex.getCode());
        verify(auditTaskMapper, never()).markApproved(anyLong(), anyLong(), anyString(), any());
    }

    @Test
    void approveWritesAuditTimeAndOperator() {
        when(auditTaskMapper.selectByBiz("goods", BIZ_ID)).thenReturn(task(0));
        when(auditTaskMapper.selectById(9001L)).thenReturn(task(0), task(1));
        when(auditTaskMapper.markApproved(eq(9001L), eq(AUDITOR), eq("admin"), any(LocalDateTime.class)))
                .thenReturn(1);

        auditService.approveByBiz("goods", BIZ_ID, AUDITOR, "admin");

        verify(auditTaskMapper).markApproved(eq(9001L), eq(AUDITOR), eq("admin"), any(LocalDateTime.class));
    }

    @Test
    void resubmitOnlyFromRejected() {
        when(auditTaskMapper.selectByBiz("goods", BIZ_ID)).thenReturn(task(1));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> auditService.resubmitByBiz("goods", BIZ_ID));

        assertEquals(2002, ex.getCode());
        verify(auditTaskMapper, never()).markResubmitted(anyLong());
    }

    @Test
    void resubmitClearsRejectReason() {
        when(auditTaskMapper.selectByBiz("goods", BIZ_ID)).thenReturn(task(2));
        when(auditTaskMapper.markResubmitted(9001L)).thenReturn(1);
        when(auditTaskMapper.selectById(9001L)).thenReturn(task(0));

        AuditTaskDO result = auditService.resubmitByBiz("goods", BIZ_ID);

        assertEquals(AuditStatusEnum.PENDING.getStatus(), result.getStatus());
        verify(auditTaskMapper).markResubmitted(9001L);
    }

    @Test
    void submitIsIdempotentPerBiz() {
        when(auditTaskMapper.selectByBiz("goods", BIZ_ID)).thenReturn(task(0));

        Long id = auditService.submit("goods", BIZ_ID, APPLICANT, "闲置：自行车", "其他 · 九成新 · ¥120.00");

        assertEquals(9001L, id);
        verify(auditTaskMapper, never()).insert(any(AuditTaskDO.class));
    }
}
