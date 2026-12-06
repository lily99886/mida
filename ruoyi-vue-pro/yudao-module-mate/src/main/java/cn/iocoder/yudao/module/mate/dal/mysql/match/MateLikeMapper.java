package cn.iocoder.yudao.module.mate.dal.mysql.match;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateLikeDO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MateLikeMapper extends BaseMapperX<MateLikeDO> {

    default MateLikeDO selectByLikerAndLikee(Long likerId, Long likeeId) {
        return selectOne(new LambdaQueryWrapperX<MateLikeDO>()
                .eq(MateLikeDO::getLikerId, likerId)
                .eq(MateLikeDO::getLikeeId, likeeId));
    }

    /**
     * 删除喜欢记录必须物理 DELETE（uk_liker_likee 同理）：
     * 解除搭子时清掉，重新喜欢才不会撞唯一键，也避免"对方单向还留着喜欢、我一喜欢就又匹配上"。
     */
    @Delete("DELETE FROM mate_like WHERE liker_id = #{likerId} AND likee_id = #{likeeId}")
    int deletePhysicallyByLikerAndLikee(@Param("likerId") Long likerId, @Param("likeeId") Long likeeId);
}
