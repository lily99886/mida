package cn.iocoder.yudao.module.mate.service.auth;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.AuthRecordDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.AuthRecordMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.framework.crypto.PhoneCryptoService;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.user.CreditService;
import cn.iocoder.yudao.module.system.service.oauth2.OAuth2TokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 实名认证留痕与变更审核单测：
 * 首次实名也必须进审批（不提前升级等级）；同一证件号重复提交幂等；
 * 换证件号必须转人工审批且不降级；审批中不允许再次提交。
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplIdentityTest {

    private static final Long USER_ID = 4001L;
    private static final Integer REAL_NAME = 1;

    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private AuthRecordMapper authRecordMapper;
    @Mock
    private PhoneCryptoService phoneCryptoService;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private MateMailService mateMailService;
    @Mock
    private OAuth2TokenService oauth2TokenService;
    @Mock
    private CreditService creditService;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private AuthServiceImpl authService;

    private SysUserDO user(int authLevel, int creditScore) {
        return SysUserDO.builder().userId(USER_ID).nickname("小觅")
                .authLevel(authLevel).creditScore(creditScore).build();
    }

    private AuthRecordDO record(long id, int verifyResult, String idCardMask) {
        return AuthRecordDO.builder().recordId(id).userId(USER_ID).authType(REAL_NAME)
                .authLevel(2).verifyResult(verifyResult).idCardMask(idCardMask)
                .realNameMask("张*").build();
    }

    @Test
    void firstRealNameStoresOnlyMaskedIdentityAndWaitsForAudit() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user(1, 0));
        when(authRecordMapper.selectLatestByResult(USER_ID, REAL_NAME, 1)).thenReturn(null);

        authService.submitVerification(USER_ID, REAL_NAME, "digest", null, "张三", "513401199901011234");

        ArgumentCaptor<AuthRecordDO> captor = ArgumentCaptor.forClass(AuthRecordDO.class);
        verify(authRecordMapper).insert(captor.capture());
        AuthRecordDO saved = captor.getValue();
        assertEquals("张*", saved.getRealNameMask());
        assertEquals("513401********1234", saved.getIdCardMask());
        // 提交后是"待审批"(3)，审批通过前不生效
        assertEquals(3, saved.getVerifyResult());
        assertEquals(2, saved.getAuthLevel());
        verify(auditService).submit(eq("auth"), any(), eq(USER_ID), anyString(), anyString());
        // 审批未通过：不升级等级、不发信用分
        verify(sysUserMapper, never()).updateById(any(SysUserDO.class));
        verify(creditService, never()).change(anyLong(), anyInt(), anyString(), anyString());
    }

    @Test
    void sameIdCardIsIdempotent() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user(2, 600));
        when(authRecordMapper.selectLatestByResult(USER_ID, REAL_NAME, 1))
                .thenReturn(record(9001L, 1, "513401********1234"));

        Long recordId = authService.submitVerification(USER_ID, REAL_NAME, "digest", null,
                "张三", "513401199901011234");

        assertEquals(9001L, recordId);
        verify(authRecordMapper, never()).insert(any(AuthRecordDO.class));
    }

    @Test
    void changedIdCardGoesToManualReviewWithoutDowngrade() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user(2, 600));
        when(authRecordMapper.selectLatestByResult(USER_ID, REAL_NAME, 1))
                .thenReturn(record(9001L, 1, "513401********1234"));
        when(authRecordMapper.selectLatest(USER_ID, REAL_NAME))
                .thenReturn(record(9001L, 1, "513401********1234"));

        authService.submitVerification(USER_ID, REAL_NAME, "digest", null,
                "李四", "513401199901015678");

        ArgumentCaptor<AuthRecordDO> captor = ArgumentCaptor.forClass(AuthRecordDO.class);
        verify(authRecordMapper).insert(captor.capture());
        assertEquals(3, captor.getValue().getVerifyResult());
        assertEquals("李*", captor.getValue().getRealNameMask());
        assertEquals("513401********5678", captor.getValue().getIdCardMask());
        // 原认证继续有效：等级不动、也不再补信用分
        verify(sysUserMapper, never()).updateById(any(SysUserDO.class));
        verify(creditService, never()).change(anyLong(), anyInt(), anyString(), anyString());
    }

    @Test
    void pendingChangeRejectsAnotherSubmit() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user(2, 600));
        when(authRecordMapper.selectLatestByResult(USER_ID, REAL_NAME, 1))
                .thenReturn(record(9001L, 1, "513401********1234"));
        when(authRecordMapper.selectLatest(USER_ID, REAL_NAME))
                .thenReturn(record(9002L, 3, "513401********5678"));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> authService.submitVerification(USER_ID, REAL_NAME, "digest", null,
                        "王五", "513401199901019999"));
        assertEquals(1001011, ex.getCode());
    }

    @Test
    void identityStatusReportsMaskedInfoAndPendingFlag() {
        AuthRecordDO passed = record(9001L, 1, "513401********1234");
        when(authRecordMapper.selectLatestByResult(USER_ID, REAL_NAME, 1)).thenReturn(passed);
        when(authRecordMapper.selectLatest(USER_ID, REAL_NAME)).thenReturn(passed);

        AuthService.IdentityStatus status = authService.getIdentityStatus(USER_ID);
        assertTrue(status.verified());
        assertEquals("张*", status.realNameMask());
        assertEquals("513401********1234", status.idCardMask());
        assertFalse(status.pendingChange());

        when(authRecordMapper.selectLatest(USER_ID, REAL_NAME)).thenReturn(record(9002L, 3, "513401********5678"));
        AuthService.IdentityStatus pending = authService.getIdentityStatus(USER_ID);
        assertTrue(pending.pendingChange());
        assertEquals(9002L, pending.pendingRecordId());
    }

    @Test
    void identityStatusWithoutRealNameIsUnverified() {
        when(authRecordMapper.selectLatestByResult(USER_ID, REAL_NAME, 1)).thenReturn(null);
        when(authRecordMapper.selectLatest(USER_ID, REAL_NAME)).thenReturn(null);

        AuthService.IdentityStatus status = authService.getIdentityStatus(USER_ID);
        assertFalse(status.verified());
        assertNull(status.realNameMask());
        assertFalse(status.pendingChange());
    }

    @Test
    void approveChangeKeepsOnlyOnePassedRecord() {
        // 换证审核通过：新记录生效，旧的"已通过"作废，认证记录里只剩一条
        when(authRecordMapper.selectById(9002L)).thenReturn(record(9002L, 3, "513401********5678"));
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user(2, 600));

        authService.reviewAuthRecord(9002L, 1, null, "admin", 1L, null);

        verify(authRecordMapper).deleteSupersededPassed(USER_ID, REAL_NAME, 9002L);
        verify(authRecordMapper).updateById(any(AuthRecordDO.class));
    }

    @Test
    void rejectedSchoolReportReusesRecordAndReturnsToPending() {
        // report_no 唯一，驳回后重提同一份报告只能复用原记录，不能插新行
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user(2, 600));
        when(authRecordMapper.selectLatest(USER_ID, 2)).thenReturn(null);
        AuthRecordDO failed = AuthRecordDO.builder().recordId(9100L).userId(USER_ID)
                .authType(2).reportNo("XJ20261206001").verifyResult(2).build();
        when(authRecordMapper.selectByReportNo("XJ20261206001")).thenReturn(failed);
        when(authRecordMapper.resetForResubmit(9100L, "digest-new")).thenReturn(1);
        when(auditService.getByBiz("auth", 9100L)).thenReturn(AuditTaskDO.builder()
                .id(9200L).bizType("auth").bizId(9100L).status(2).build());

        Long recordId = authService.submitVerification(USER_ID, 2, "digest-new", "XJ20261206001", null, null);

        assertEquals(9100L, recordId);
        verify(authRecordMapper, never()).insert(any(AuthRecordDO.class));
        verify(auditService).resubmitByBiz("auth", 9100L);
    }

    @Test
    void schoolReportBoundToAnotherUserIsRejected() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user(2, 600));
        when(authRecordMapper.selectLatest(USER_ID, 2)).thenReturn(null);
        AuthRecordDO others = AuthRecordDO.builder().recordId(9101L).userId(9999L)
                .authType(2).reportNo("XJ-OTHER").verifyResult(2).build();
        when(authRecordMapper.selectByReportNo("XJ-OTHER")).thenReturn(others);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> authService.submitVerification(USER_ID, 2, "digest", "XJ-OTHER", null, null));

        assertEquals(2002001, ex.getCode());
    }

    @Test
    void rejectChangeKeepsOriginalPassedRecord() {
        when(authRecordMapper.selectById(9002L)).thenReturn(record(9002L, 3, "513401********5678"));

        authService.reviewAuthRecord(9002L, 2, "材料不清晰，请重新提交", "admin", 1L, null);

        // 驳回不动原实名：不能顺手把旧的有效记录删掉
        verify(authRecordMapper, never()).deleteSupersededPassed(anyLong(), anyInt(), anyLong());
        verify(sysUserMapper, never()).updateById(any(SysUserDO.class));
        verify(auditService).rejectByBiz(eq("auth"), eq(9002L), eq("材料不清晰，请重新提交"), eq(1L), eq("admin"));
    }
}
