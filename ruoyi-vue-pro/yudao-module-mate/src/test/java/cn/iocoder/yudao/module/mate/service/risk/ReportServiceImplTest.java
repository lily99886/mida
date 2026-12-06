package cn.iocoder.yudao.module.mate.service.risk;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsItemDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.im.ImSessionDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateDemandDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.moment.MomentPostDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskBlacklistDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskDispositionDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskReportDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.WalletTransferDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsItemMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.im.ImSessionMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateDemandMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.moment.MomentPostMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskBlacklistMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskDispositionMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskReportMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.WalletTransferMapper;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.goods.GoodsService;
import cn.iocoder.yudao.module.mate.service.match.DemandService;
import cn.iocoder.yudao.module.mate.service.moment.MomentPostService;
import cn.iocoder.yudao.module.mate.service.user.CreditService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B-13：举报目标必须真实存在，否则可以对着不存在的 id 无限刷举报工单。
 */
@ExtendWith(MockitoExtension.class)
class ReportServiceImplTest {

    private static final Long REPORTER = 1007L;
    private static final Long TARGET = 7001L;

    @Mock
    private RiskReportMapper reportMapper;
    @Mock
    private RiskBlacklistMapper blacklistMapper;
    @Mock
    private RiskDispositionMapper dispositionMapper;
    @Mock
    private DemandService demandService;
    @Mock
    private GoodsService goodsService;
    @Mock
    private MomentPostService momentPostService;
    @Mock
    private GoodsItemMapper goodsItemMapper;
    @Mock
    private MateDemandMapper mateDemandMapper;
    @Mock
    private MomentPostMapper momentPostMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private ImSessionMapper imSessionMapper;
    @Mock
    private WalletTransferMapper walletTransferMapper;
    @Mock
    private CreditService creditService;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private ReportServiceImpl reportService;

    @Test
    void existingTargetInsertsReport() {
        when(sysUserMapper.selectById(TARGET)).thenReturn(new SysUserDO());

        reportService.createReport(REPORTER, 1, TARGET, 1, null);

        verify(reportMapper).insert(any(RiskReportDO.class));
    }

    @Test
    void missingTargetRejectedWith1006002() {
        when(momentPostMapper.selectById(TARGET)).thenReturn(null);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> reportService.createReport(REPORTER, 2, TARGET, 1, null));

        assertEquals(1006002, ex.getCode());
        verify(reportMapper, never()).insert(any(RiskReportDO.class));
    }

    @Test
    void everyTargetTypeHitsItsOwnMapper() {
        // 六种目标类型各查各的表；漏掉任何一种都等于给刷单留口子
        when(sysUserMapper.selectById(TARGET)).thenReturn(new SysUserDO());
        when(momentPostMapper.selectById(TARGET)).thenReturn(new MomentPostDO());
        when(imSessionMapper.selectById(TARGET)).thenReturn(new ImSessionDO());
        when(walletTransferMapper.selectById(TARGET)).thenReturn(new WalletTransferDO());
        when(goodsItemMapper.selectById(TARGET)).thenReturn(new GoodsItemDO());
        when(mateDemandMapper.selectById(TARGET)).thenReturn(new MateDemandDO());

        for (int targetType = 1; targetType <= 6; targetType++) {
            reportService.createReport(REPORTER, targetType, TARGET, 1, null);
        }

        verify(sysUserMapper).selectById(TARGET);
        verify(momentPostMapper).selectById(TARGET);
        verify(imSessionMapper).selectById(TARGET);
        verify(walletTransferMapper).selectById(TARGET);
        verify(goodsItemMapper).selectById(TARGET);
        verify(mateDemandMapper).selectById(TARGET);
    }

    /**
     * 封禁必须写处置流水：risk_blacklist 解封时会被物理删除，
     * 只有流水能证明"谁在什么时候因为什么封了这个人"。
     */
    @Test
    void banWritesDispositionLog() {
        reportService.addBlacklist(TARGET, 3, "举报查实", 1L, "admin");

        verify(blacklistMapper).insert(any(RiskBlacklistDO.class));
        verify(dispositionMapper).insert(any(RiskDispositionDO.class));
    }

    @Test
    void unbanAlsoWritesDispositionLog() {
        reportService.removeBlacklist(TARGET, 1L, "admin");

        verify(blacklistMapper).delete(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class));
        verify(dispositionMapper).insert(any(RiskDispositionDO.class));
    }

    @Test
    void undefinedTargetTypeRejectedWith1001() {
        ServiceException ex = assertThrows(ServiceException.class,
                () -> reportService.createReport(REPORTER, 7, TARGET, 1, null));

        assertEquals(1001, ex.getCode());
        verify(reportMapper, never()).insert(any(RiskReportDO.class));
    }
}
