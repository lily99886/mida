package cn.iocoder.yudao.module.mate.dal.mysql.goods;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderTrackDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface GoodsOrderTrackMapper extends BaseMapperX<GoodsOrderTrackDO> {

    default List<GoodsOrderTrackDO> selectByOrder(Long orderId) {
        return selectList(new LambdaQueryWrapperX<GoodsOrderTrackDO>()
                .eq(GoodsOrderTrackDO::getOrderId, orderId)
                .orderByAsc(GoodsOrderTrackDO::getHappenTime)
                .orderByAsc(GoodsOrderTrackDO::getNode));
    }

    default GoodsOrderTrackDO selectByOrderAndNode(Long orderId, Integer node) {
        return selectOne(new LambdaQueryWrapperX<GoodsOrderTrackDO>()
                .eq(GoodsOrderTrackDO::getOrderId, orderId)
                .eq(GoodsOrderTrackDO::getNode, node));
    }
}
