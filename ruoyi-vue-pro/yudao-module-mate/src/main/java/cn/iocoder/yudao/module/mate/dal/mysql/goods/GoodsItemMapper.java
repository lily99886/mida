package cn.iocoder.yudao.module.mate.dal.mysql.goods;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsItemDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface GoodsItemMapper extends BaseMapperX<GoodsItemDO> {

    /**
     * 在售列表。排序：latest(默认) / priceAsc / priceDesc。
     * 价格排序的游标是「价格+商品ID」复合键：只按 price 做 > 比较会漏掉同价商品，
     * 只按 id 又无法与价格排序共存，所以两者都带上，构成稳定全序。
     */
    default List<GoodsItemDO> selectOnSale(String category, String cityCode, String keyword, Long sellerId,
                                           String sort, BigDecimal cursorPrice, Long cursorId, int limit) {
        LambdaQueryWrapperX<GoodsItemDO> wrapper = new LambdaQueryWrapperX<GoodsItemDO>()
                .eq(GoodsItemDO::getStatus, 0)
                .eqIfPresent(GoodsItemDO::getCategory, category)
                .eqIfPresent(GoodsItemDO::getCityCode, cityCode)
                .eqIfPresent(GoodsItemDO::getSellerId, sellerId);
        // 公开列表只展示审批通过的；mine=1（sellerId 非空）要看到自己的待审/驳回，
        // 否则用户刚发布就"我的二手里什么都没有"，也无法点修改重提
        if (sellerId == null) {
            wrapper.eq(GoodsItemDO::getAuditStatus, 1);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(GoodsItemDO::getTitle, keyword)
                    .or().like(GoodsItemDO::getDescription, keyword));
        }
        boolean priceSort = "priceAsc".equals(sort) || "priceDesc".equals(sort);
        if (priceSort && cursorPrice != null) {
            if ("priceAsc".equals(sort)) {
                wrapper.and(w -> w.gt(GoodsItemDO::getPrice, cursorPrice)
                        .or(q -> q.eq(GoodsItemDO::getPrice, cursorPrice).gt(GoodsItemDO::getGoodsId, cursorId)));
                wrapper.orderByAsc(GoodsItemDO::getPrice).orderByAsc(GoodsItemDO::getGoodsId);
            } else {
                wrapper.and(w -> w.lt(GoodsItemDO::getPrice, cursorPrice)
                        .or(q -> q.eq(GoodsItemDO::getPrice, cursorPrice).lt(GoodsItemDO::getGoodsId, cursorId)));
                wrapper.orderByDesc(GoodsItemDO::getPrice).orderByDesc(GoodsItemDO::getGoodsId);
            }
        } else if (priceSort) {
            if ("priceAsc".equals(sort)) {
                wrapper.orderByAsc(GoodsItemDO::getPrice).orderByAsc(GoodsItemDO::getGoodsId);
            } else {
                wrapper.orderByDesc(GoodsItemDO::getPrice).orderByDesc(GoodsItemDO::getGoodsId);
            }
        } else {
            wrapper.ltIfPresent(GoodsItemDO::getGoodsId, cursorId);
            wrapper.orderByDesc(GoodsItemDO::getGoodsId);
        }
        return selectListLimitN(wrapper, limit);
    }

    /** 管理端审批队列：按审批状态过滤（默认全部），新提交的排在前面 */
    default PageResult<GoodsItemDO> selectReviewPage(PageParam pageParam, Integer auditStatus) {
        return selectPage(pageParam, new LambdaQueryWrapperX<GoodsItemDO>()
                .eqIfPresent(GoodsItemDO::getAuditStatus, auditStatus)
                .orderByDesc(GoodsItemDO::getGoodsId));
    }

    /** 某卖家在售商品（M5 主页用） */
    default List<GoodsItemDO> selectOnSaleBySeller(Long sellerId, int limit) {
        return selectListLimitN(new LambdaQueryWrapperX<GoodsItemDO>()
                .eq(GoodsItemDO::getSellerId, sellerId)
                .eq(GoodsItemDO::getStatus, 0)
                .eq(GoodsItemDO::getAuditStatus, 1)
                .orderByDesc(GoodsItemDO::getGoodsId), limit);
    }

    /** 我的二手：全部状态（在售/锁定/已完成/已下架），用于"我的二手"页 */
    default List<GoodsItemDO> selectMine(Long sellerId, Integer status, Long beforeId, int limit) {
        return selectListLimitN(new LambdaQueryWrapperX<GoodsItemDO>()
                .eq(GoodsItemDO::getSellerId, sellerId)
                .eqIfPresent(GoodsItemDO::getStatus, status)
                .ltIfPresent(GoodsItemDO::getGoodsId, beforeId)
                .orderByDesc(GoodsItemDO::getGoodsId), limit);
    }

    /**
     * 下单锁定：status + version 双条件，影响 0 行即"已被别人买走"。
     * 原生 SQL 必须显式带 deleted，@TableLogic 不会自动拼到 @Update 里。
     */
    @Update("UPDATE goods_item SET status = 1, version = version + 1, update_time = NOW() "
            + "WHERE goods_id = #{goodsId} AND status = 0 AND audit_status = 1 AND version = #{version} AND deleted = b'0'")
    int lock(@Param("goodsId") Long goodsId, @Param("version") Integer version);

    @Update("UPDATE goods_item SET status = 2, version = version + 1, update_time = NOW() "
            + "WHERE goods_id = #{goodsId} AND status = 1 AND deleted = b'0'")
    int markSold(@Param("goodsId") Long goodsId);

    @Update("UPDATE goods_item SET status = 3, version = version + 1, update_time = NOW() "
            + "WHERE goods_id = #{goodsId} AND status = 0 AND seller_id = #{sellerId} AND deleted = b'0'")
    int offShelf(@Param("goodsId") Long goodsId, @Param("sellerId") Long sellerId);

    /** 订单取消/超时：锁定的商品放回在售，否则商品会永远卡在"已锁定"没人能买 */
    @Update("UPDATE goods_item SET status = 0, version = version + 1, update_time = NOW() "
            + "WHERE goods_id = #{goodsId} AND status = 1 AND deleted = b'0'")
    int release(@Param("goodsId") Long goodsId);

    @Update("UPDATE goods_item SET view_count = view_count + 1, update_time = NOW() "
            + "WHERE goods_id = #{goodsId} AND deleted = b'0'")
    int incrementView(@Param("goodsId") Long goodsId);

    /** 平台强制下架（举报查实）：不校验 seller，在售/锁定都直接下架 */
    @Update("UPDATE goods_item SET status = 3, version = version + 1, update_time = NOW() "
            + "WHERE goods_id = #{goodsId} AND status IN (0, 1) AND deleted = b'0'")
    int takedown(@Param("goodsId") Long goodsId);
}
