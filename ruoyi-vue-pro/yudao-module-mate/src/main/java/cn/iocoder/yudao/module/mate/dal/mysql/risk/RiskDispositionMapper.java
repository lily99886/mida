package cn.iocoder.yudao.module.mate.dal.mysql.risk;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskDispositionDO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RiskDispositionMapper extends BaseMapperX<RiskDispositionDO> {

    /** 某用户的处置流水，新的在前 */
    default PageResult<RiskDispositionDO> selectPageByUser(PageParam pageParam, Long userId) {
        return selectPage(pageParam, new LambdaQueryWrapperX<RiskDispositionDO>()
                .eq(RiskDispositionDO::getUserId, userId)
                .orderByDesc(RiskDispositionDO::getId));
    }
}
