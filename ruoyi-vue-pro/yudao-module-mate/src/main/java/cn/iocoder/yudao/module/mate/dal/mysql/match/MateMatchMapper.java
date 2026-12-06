package cn.iocoder.yudao.module.mate.dal.mysql.match;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateMatchDO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MateMatchMapper extends BaseMapperX<MateMatchDO> {

    default MateMatchDO selectByLowHigh(Long lowId, Long highId) {
        return selectOne(new LambdaQueryWrapperX<MateMatchDO>()
                .eq(MateMatchDO::getUserLowId, lowId)
                .eq(MateMatchDO::getUserHighId, highId));
    }

    /**
     * 解除搭子必须物理 DELETE：uk_low_high 是唯一键，逻辑删除后行还在，
     * 重新喜欢时会撞唯一键，用户就永远加不回这个搭子。
     */
    @Delete("DELETE FROM mate_match WHERE match_id = #{matchId}")
    int deletePhysicallyById(@Param("matchId") Long matchId);

    /** 我的搭子：任一列等于我，按 match_id 倒序做游标（雪花 ID 单调递增） */
    default List<MateMatchDO> selectByUser(Long userId, Long beforeId, int limit) {
        return selectListLimitN(new LambdaQueryWrapperX<MateMatchDO>()
                .and(true, w -> w.eq(MateMatchDO::getUserLowId, userId)
                        .or().eq(MateMatchDO::getUserHighId, userId))
                .lt(beforeId != null, MateMatchDO::getMatchId, beforeId)
                .orderByDesc(MateMatchDO::getMatchId), limit);
    }

    /**
     * 我的全部搭子 ID（不含自己）。
     * 附近的人 / 滑卡候选要剔除已经是搭子的人，否则"加完好友刷新还在推荐里"，
     * 用户会以为没加上。一条 SQL 取完，避免对每个候选都查一次 match 表。
     */
    @Select("SELECT user_high_id FROM mate_match WHERE user_low_id = #{userId} "
            + "UNION SELECT user_low_id FROM mate_match WHERE user_high_id = #{userId}")
    List<Long> selectPeerIds(@Param("userId") Long userId);
}
