package cn.iocoder.yudao.module.mate.dal.mysql.auth;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.AuthRecordDO;
import cn.iocoder.yudao.module.mate.enums.AuthEnums;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AuthRecordMapper extends BaseMapperX<AuthRecordDO> {

    default AuthRecordDO selectByReportNo(String reportNo) {
        return selectOne(new LambdaQueryWrapperX<AuthRecordDO>()
                .eq(AuthRecordDO::getReportNo, reportNo));
    }

    /**
     * 驳回后重提同一份学籍报告：复用原记录（report_no 有唯一索引，不能再插一条），
     * 把结论拉回待人工并清掉上一次的审核人/有效期，审批单由服务层 resubmit。
     */
    default int resetForResubmit(Long recordId, String materialDigest) {
        return update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<AuthRecordDO>()
                .eq(AuthRecordDO::getRecordId, recordId)
                .eq(AuthRecordDO::getVerifyResult, AuthEnums.VerifyResult.FAIL.getResult())
                .set(AuthRecordDO::getVerifyResult, AuthEnums.VerifyResult.MANUAL.getResult())
                .set(AuthRecordDO::getMaterialDigest, materialDigest)
                .set(AuthRecordDO::getOperator, null)
                .set(AuthRecordDO::getExpireAt, null));
    }

    /**
     * 某用户最近一条认证记录（不分类型、不限结论）。
     * 管理端用户列表要用"最近认证时间"做列，不能把 authType 传成 null——
     * {@code selectLatest} 用的是 eq，null 会拼成 {@code auth_type = null} 查不到任何行。
     */
    default AuthRecordDO selectLatestByUser(Long userId) {
        return selectOne(new LambdaQueryWrapperX<AuthRecordDO>()
                .eq(AuthRecordDO::getUserId, userId)
                .orderByDesc(AuthRecordDO::getRecordId)
                .last("LIMIT 1"));
    }

    default PageResult<AuthRecordDO> selectPage(PageParam pageParam, Integer verifyResult) {
        return selectPage(pageParam, new LambdaQueryWrapperX<AuthRecordDO>()
                .eqIfPresent(AuthRecordDO::getVerifyResult, verifyResult)
                .orderByDesc(AuthRecordDO::getRecordId));
    }

    default java.util.List<AuthRecordDO> selectCursorList(Long beforeId, int size, Integer verifyResult) {
        return selectList(new LambdaQueryWrapperX<AuthRecordDO>()
                .ltIfPresent(AuthRecordDO::getRecordId, beforeId)
                .eqIfPresent(AuthRecordDO::getVerifyResult, verifyResult)
                .orderByDesc(AuthRecordDO::getRecordId)
                .last("LIMIT " + (size + 1)));
    }

    /** 我的认证记录：按用户过滤，历史永久可查（"提交认证和认证进度要一直保留"） */
    default java.util.List<AuthRecordDO> selectByUserCursor(Long userId, Long beforeId, int size) {
        return selectList(new LambdaQueryWrapperX<AuthRecordDO>()
                .eq(AuthRecordDO::getUserId, userId)
                .ltIfPresent(AuthRecordDO::getRecordId, beforeId)
                .orderByDesc(AuthRecordDO::getRecordId)
                .last("LIMIT " + (size + 1)));
    }

    /** 某类型最近一条通过的记录：判定"已实名/已学生认证"以及比对是否换了身份要素 */
    default AuthRecordDO selectLatestByResult(Long userId, Integer authType, Integer verifyResult) {
        return selectOne(new LambdaQueryWrapperX<AuthRecordDO>()
                .eq(AuthRecordDO::getUserId, userId)
                .eq(AuthRecordDO::getAuthType, authType)
                .eq(AuthRecordDO::getVerifyResult, verifyResult)
                .orderByDesc(AuthRecordDO::getRecordId)
                .last("LIMIT 1"));
    }

    /** 某类型最近一条记录（不限结论）：用来判断有没有正在审核中的变更申请 */
    default AuthRecordDO selectLatest(Long userId, Integer authType) {
        return selectOne(new LambdaQueryWrapperX<AuthRecordDO>()
                .eq(AuthRecordDO::getUserId, userId)
                .eq(AuthRecordDO::getAuthType, authType)
                .orderByDesc(AuthRecordDO::getRecordId)
                .last("LIMIT 1"));
    }

    /**
     * 作废同一用户同类型的其它"已通过"记录（保留 keepRecordId）。
     * 实名/学籍对一个人只应有一条生效记录：换证审核通过后，旧的那条要退出生效名单，
     * 否则认证记录里会同时挂着两条"已通过"，看起来像是可以同时实名两个人。
     */
    default int deleteSupersededPassed(Long userId, Integer authType, Long keepRecordId) {
        return delete(new LambdaQueryWrapperX<AuthRecordDO>()
                .eq(AuthRecordDO::getUserId, userId)
                .eq(AuthRecordDO::getAuthType, authType)
                .eq(AuthRecordDO::getVerifyResult, 1)
                .ne(AuthRecordDO::getRecordId, keepRecordId));
    }
}
