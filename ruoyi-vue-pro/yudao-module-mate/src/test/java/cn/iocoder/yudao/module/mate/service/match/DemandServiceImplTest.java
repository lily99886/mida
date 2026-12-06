package cn.iocoder.yudao.module.mate.service.match;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateDemandDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateSignupDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.im.NotifyRecordMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateDemandMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateSignupMapper;
import cn.iocoder.yudao.module.mate.enums.DemandStatusEnum;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.enums.audit.AuditStatusEnum;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
 * B-14：草稿提交审核的归属校验 + 状态跃迁白名单（判定表驱动）。
 * 只有「发起者 + 草稿态」这一格允许通过，其余一律拦。
 */
@ExtendWith(MockitoExtension.class)
class DemandServiceImplTest {

    private static final Long OWNER = 1007L;
    private static final Long OTHER = 1008L;
    private static final Long DEMAND_ID = 4001L;

    @Mock
    private MateDemandMapper demandMapper;
    @Mock
    private MateSignupMapper signupMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private NotifyRecordMapper notifyRecordMapper;
    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RLock lock;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private DemandServiceImpl demandService;

    @BeforeEach
    void setUp() {
        lenient().when(redissonClient.getLock(anyString())).thenReturn(lock);
    }

    private MateDemandDO demand(Integer status) {
        return MateDemandDO.builder().demandId(DEMAND_ID).publisherId(OWNER).status(status).build();
    }

    @Test
    void draftOwnerSubmitsToAuditing() {
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand(DemandStatusEnum.DRAFT.getStatus()));

        demandService.submitForAudit(OWNER, DEMAND_ID);

        ArgumentCaptor<MateDemandDO> captor = ArgumentCaptor.forClass(MateDemandDO.class);
        verify(demandMapper).updateById(captor.capture());
        assertEquals(DEMAND_ID, captor.getValue().getDemandId());
        assertEquals(DemandStatusEnum.AUDITING.getStatus(), captor.getValue().getStatus());
    }

    @Test
    void nonOwnerRejectedWith1004() {
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand(DemandStatusEnum.DRAFT.getStatus()));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> demandService.submitForAudit(OTHER, DEMAND_ID));

        assertEquals(1004, ex.getCode());
        verify(demandMapper, never()).updateById(any(MateDemandDO.class));
    }

    @Test
    void nonDraftStatusRejectedWith2002002() {
        // 审核中/招募中/已成团/进行中/已结束/已关闭 都不存在「提交审核」这条跃迁
        for (Integer status : new Integer[]{1, 2, 3, 4, 5, 6}) {
            when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand(status));

            ServiceException ex = assertThrows(ServiceException.class,
                    () -> demandService.submitForAudit(OWNER, DEMAND_ID));

            assertEquals(2002002, ex.getCode(), "status=" + status + " 不应允许提交审核");
        }
        verify(demandMapper, never()).updateById(any(MateDemandDO.class));
    }

    @Test
    void demandNotExistsRejectedWith1002001() {
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(null);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> demandService.submitForAudit(OWNER, DEMAND_ID));

        assertEquals(1002001, ex.getCode());
        verify(demandMapper, never()).updateById(any(MateDemandDO.class));
    }

    @Test
    void quitUserCanSignupAgain() {
        // 退出(3)/被拒(2)之后必须能重新报名，否则"退出"变成不可逆操作
        MateDemandDO demand = MateDemandDO.builder().demandId(DEMAND_ID).publisherId(OWNER)
                .status(DemandStatusEnum.RECRUITING.getStatus()).needCount(3).joinedCount(1)
                .authLimit(1).genderLimit(0).build();
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand);
        when(sysUserMapper.selectById(OTHER)).thenReturn(
                SysUserDO.builder()
                        .userId(OTHER).authLevel(3).creditScore(700).gender(1).build());
        when(signupMapper.selectByDemandAndUser(DEMAND_ID, OTHER)).thenReturn(
                MateSignupDO.builder().signupId(9001L).demandId(DEMAND_ID).userId(OTHER)
                        .auditStatus(3).message("old").build());

        Long signupId = demandService.signup(OTHER, DEMAND_ID, "第二次报名");

        assertEquals(9001L, signupId);
        ArgumentCaptor<MateSignupDO> captor = ArgumentCaptor.forClass(MateSignupDO.class);
        verify(signupMapper).updateById(captor.capture());
        assertEquals(0, captor.getValue().getAuditStatus());
        assertEquals("第二次报名", captor.getValue().getMessage());
    }

    @Test
    void pendingSignupStillRejectedAsDuplicate() {
        MateDemandDO demand = MateDemandDO.builder().demandId(DEMAND_ID).publisherId(OWNER)
                .status(DemandStatusEnum.RECRUITING.getStatus()).needCount(3).joinedCount(1)
                .authLimit(1).genderLimit(0).build();
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand);
        when(sysUserMapper.selectById(OTHER)).thenReturn(
                SysUserDO.builder()
                        .userId(OTHER).authLevel(3).creditScore(700).gender(1).build());
        when(signupMapper.selectByDemandAndUser(DEMAND_ID, OTHER)).thenReturn(
                MateSignupDO.builder().signupId(9002L).demandId(DEMAND_ID).userId(OTHER)
                        .auditStatus(0).build());

        ServiceException ex = assertThrows(ServiceException.class,
                () -> demandService.signup(OTHER, DEMAND_ID, "重复"));
        assertEquals(2002004, ex.getCode());
        verify(signupMapper, never()).updateById(any(MateSignupDO.class));
    }

    // ---------------------------------------------------------------- 审核闭环

    @Test
    void rejectWithoutReasonRejectedWith1008002() {
        // 原因校验在读库之前就拦掉：不给原因连需求都不用查，避免"驳回成功但用户不知道原因"
        ServiceException ex = assertThrows(ServiceException.class,
                () -> demandService.reviewDemand(DEMAND_ID, 2, "  ", 1L, "管理员"));

        assertEquals(1008002, ex.getCode());
        verify(demandMapper, never()).updateById(any(MateDemandDO.class));
    }

    @Test
    void approveMovesToRecruitingAndTellsPublisher() {
        MateDemandDO demand = MateDemandDO.builder().demandId(DEMAND_ID).publisherId(OWNER)
                .status(DemandStatusEnum.AUDITING.getStatus()).title("爬山").build();
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand);

        demandService.reviewDemand(DEMAND_ID, 1, null, 1L, "管理员");

        ArgumentCaptor<MateDemandDO> captor = ArgumentCaptor.forClass(MateDemandDO.class);
        verify(demandMapper).updateById(captor.capture());
        assertEquals(DemandStatusEnum.RECRUITING.getStatus(), captor.getValue().getStatus());
        // 通过时把历史驳回原因清掉，否则页面会同时显示"招募中"和"驳回原因"
        assertEquals("", captor.getValue().getRejectReason());
        verify(auditService).approveByBiz(eq(AuditBizTypeEnum.DEMAND.getType()), eq(DEMAND_ID), eq(1L), anyString());
        ArgumentCaptor<cn.iocoder.yudao.module.mate.dal.dataobject.im.NotifyRecordDO> notify =
                ArgumentCaptor.forClass(cn.iocoder.yudao.module.mate.dal.dataobject.im.NotifyRecordDO.class);
        verify(notifyRecordMapper).insert(notify.capture());
        assertEquals(OWNER, notify.getValue().getUserId());
        assertEquals("DEMAND_APPROVED", notify.getValue().getBizType());
    }

    @Test
    void rejectStoresReasonAndTellsPublisherWhy() {
        MateDemandDO demand = MateDemandDO.builder().demandId(DEMAND_ID).publisherId(OWNER)
                .status(DemandStatusEnum.AUDITING.getStatus()).title("爬山").build();
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand);

        demandService.reviewDemand(DEMAND_ID, 2, " 地点描述不清晰 ", 1L, "管理员");

        ArgumentCaptor<MateDemandDO> captor = ArgumentCaptor.forClass(MateDemandDO.class);
        verify(demandMapper).updateById(captor.capture());
        assertEquals(DemandStatusEnum.REJECTED.getStatus(), captor.getValue().getStatus());
        assertEquals("地点描述不清晰", captor.getValue().getRejectReason());
        verify(auditService).rejectByBiz(eq(AuditBizTypeEnum.DEMAND.getType()), eq(DEMAND_ID),
                eq("地点描述不清晰"), eq(1L), anyString());
        ArgumentCaptor<cn.iocoder.yudao.module.mate.dal.dataobject.im.NotifyRecordDO> notify =
                ArgumentCaptor.forClass(cn.iocoder.yudao.module.mate.dal.dataobject.im.NotifyRecordDO.class);
        verify(notifyRecordMapper).insert(notify.capture());
        assertEquals("DEMAND_REJECTED", notify.getValue().getBizType());
        org.junit.jupiter.api.Assertions.assertTrue(notify.getValue().getPayload().contains("地点描述不清晰"));
    }

    @Test
    void rejectedDemandHiddenFromOthersVisibleToOwner() {
        MateDemandDO demand = MateDemandDO.builder().demandId(DEMAND_ID).publisherId(OWNER)
                .status(DemandStatusEnum.REJECTED.getStatus()).rejectReason("信息不全").build();
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand);

        // 发起者能看到自己的驳回单与原因
        assertEquals(demand, demandService.getDemandForViewer(DEMAND_ID, OWNER));
        // 其他人按"不存在"处理，未过审内容不进广场
        ServiceException ex = assertThrows(ServiceException.class,
                () -> demandService.getDemandForViewer(DEMAND_ID, OTHER));
        assertEquals(1002001, ex.getCode());
    }

    @Test
    void editingRejectedDemandResubmitsForAudit() {
        MateDemandDO demand = MateDemandDO.builder().demandId(DEMAND_ID).publisherId(OWNER)
                .status(DemandStatusEnum.REJECTED.getStatus()).title("旧标题").needCount(3)
                .joinedCount(1).rejectReason("信息不全").build();
        when(demandMapper.selectById(DEMAND_ID)).thenReturn(demand);

        demandService.updateDemand(OWNER, DEMAND_ID, MateDemandDO.builder().title("新标题").build());

        ArgumentCaptor<MateDemandDO> captor = ArgumentCaptor.forClass(MateDemandDO.class);
        verify(demandMapper, org.mockito.Mockito.atLeast(2)).updateById(captor.capture());
        MateDemandDO resubmit = captor.getAllValues().get(1);
        assertEquals(DemandStatusEnum.AUDITING.getStatus(), resubmit.getStatus());
        // 重新提交时清掉旧驳回原因，否则详情页会同时显示"审核中"和上次的驳回理由
        assertEquals("", resubmit.getRejectReason());
        verify(auditService).submit(eq(AuditBizTypeEnum.DEMAND.getType()), eq(DEMAND_ID),
                eq(OWNER), anyString(), anyString());
    }

    @Test
    void mySignupStatusIsNullWhenNeverSignedUp() {
        assertNull(demandService.mySignupStatus(DEMAND_ID, OTHER));
    }

    @Test
    void mySignupStatusReadsPendingSignup() {
        when(signupMapper.selectByDemandAndUser(DEMAND_ID, OTHER)).thenReturn(
                MateSignupDO.builder().signupId(9003L).demandId(DEMAND_ID).userId(OTHER)
                        .auditStatus(AuditStatusEnum.PENDING.getStatus()).build());

        assertEquals(AuditStatusEnum.PENDING.getStatus(), demandService.mySignupStatus(DEMAND_ID, OTHER));
    }
}
