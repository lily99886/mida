package cn.iocoder.yudao.module.mate.dal.mysql.match;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateDemandDO;
import cn.iocoder.yudao.module.mate.enums.DemandJoinModeEnum;
import cn.iocoder.yudao.module.mate.enums.DemandStatusEnum;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface MateDemandMapper extends BaseMapperX<MateDemandDO> {

    default PageResult<MateDemandDO> selectPage(PageParam pageParam, String cityCode, String activityType, Integer status) {
        return selectPage(pageParam, new LambdaQueryWrapperX<MateDemandDO>()
                .eqIfPresent(MateDemandDO::getCityCode, cityCode)
                .eqIfPresent(MateDemandDO::getActivityType, activityType)
                .eqIfPresent(MateDemandDO::getStatus, status)
                .orderByDesc(MateDemandDO::getDemandId));
    }

    /**
     * 游标分页 + 排序。游标必须与排序字段一致，否则翻页会重复/漏项：
     * - latest：只按 demand_id 倒序，游标就是 demandId；
     * - hot：按 joined_count 倒序，游标是「已报名人数 + demandId」；
     * - soon：按 start_time 升序，游标是「开始时间秒 + demandId」。
     */
    default List<MateDemandDO> selectCursorList(String sort, Integer hotValue, LocalDateTime soonValue,
                                                Long beforeId, int size, String cityCode,
                                                String activityType, Integer status) {
        LambdaQueryWrapperX<MateDemandDO> wrapper = new LambdaQueryWrapperX<MateDemandDO>()
                .eqIfPresent(MateDemandDO::getCityCode, cityCode)
                .eqIfPresent(MateDemandDO::getActivityType, activityType)
                .eqIfPresent(MateDemandDO::getStatus, status);
        if ("hot".equals(sort)) {
            if (hotValue != null) {
                wrapper.and(w -> w.lt(MateDemandDO::getJoinedCount, hotValue)
                        .or(q -> q.eq(MateDemandDO::getJoinedCount, hotValue).lt(MateDemandDO::getDemandId, beforeId)));
            }
            wrapper.orderByDesc(MateDemandDO::getJoinedCount).orderByDesc(MateDemandDO::getDemandId);
        } else if ("soon".equals(sort)) {
            if (soonValue != null) {
                wrapper.and(w -> w.gt(MateDemandDO::getStartTime, soonValue)
                        .or(q -> q.eq(MateDemandDO::getStartTime, soonValue).lt(MateDemandDO::getDemandId, beforeId)));
            }
            wrapper.orderByAsc(MateDemandDO::getStartTime).orderByDesc(MateDemandDO::getDemandId);
        } else {
            wrapper.ltIfPresent(MateDemandDO::getDemandId, beforeId);
            wrapper.orderByDesc(MateDemandDO::getDemandId);
        }
        return selectListLimitN(wrapper, size + 1);
    }

    /** 提醒候选：招募中、还没提醒过、开始时间已进入提醒窗口（提前 6 小时） */
    default List<MateDemandDO> selectRemindCandidates(LocalDateTime deadline, int limit) {
        return selectListLimitN(new LambdaQueryWrapperX<MateDemandDO>()
                .eq(MateDemandDO::getStatus, DemandStatusEnum.RECRUITING.getStatus())
                .eq(MateDemandDO::getRemindFlag, 0)
                .le(MateDemandDO::getStartTime, deadline)
                .orderByAsc(MateDemandDO::getStartTime), limit);
    }

    /** 已过开始时间但仍在招募中：定时任务按"没人拼满"关闭 */
    default List<MateDemandDO> selectExpiredRecruiting(LocalDateTime now, int limit) {
        return selectListLimitN(new LambdaQueryWrapperX<MateDemandDO>()
                .eq(MateDemandDO::getStatus, DemandStatusEnum.RECRUITING.getStatus())
                .lt(MateDemandDO::getStartTime, now)
                .orderByAsc(MateDemandDO::getStartTime), limit);
    }

    /** 我的需求：发起人视角，含全部状态 */
    default List<MateDemandDO> selectMine(Long publisherId, Long beforeId, int limit) {
        return selectListLimitN(new LambdaQueryWrapperX<MateDemandDO>()
                .eq(MateDemandDO::getPublisherId, publisherId)
                .ltIfPresent(MateDemandDO::getDemandId, beforeId)
                .orderByDesc(MateDemandDO::getDemandId), limit);
    }

    /**
     * 可参与拼单：招募中 + 直接参与 + 名额未满 + 未到截止时间 + 不是自己发的 + 我还没在名单里。
     * 名额用 joined_count &lt; need_count 在 SQL 里判，避免应用层先查后改把最后一个名额卖两次。
     */
    default List<MateDemandDO> selectJoinable(Long viewerId, Long beforeId, int limit,
                                              String cityCode, String activityType) {
        LambdaQueryWrapperX<MateDemandDO> wrapper = new LambdaQueryWrapperX<>();
        wrapper.eq(MateDemandDO::getStatus, DemandStatusEnum.RECRUITING.getStatus());
        wrapper.eq(MateDemandDO::getJoinMode, DemandJoinModeEnum.DIRECT.getMode());
        wrapper.apply("joined_count < need_count");
        wrapper.gt(MateDemandDO::getStartTime, LocalDateTime.now());
        wrapper.ne(viewerId != null, MateDemandDO::getPublisherId, viewerId);
        wrapper.ltIfPresent(MateDemandDO::getDemandId, beforeId);
        wrapper.eqIfPresent(MateDemandDO::getCityCode, cityCode);
        wrapper.eqIfPresent(MateDemandDO::getActivityType, activityType);
        if (viewerId != null) {
            // 待审核(0)也算占着位置，不能重复出现在"可参与"里
            wrapper.apply("NOT EXISTS (SELECT 1 FROM mate_signup s WHERE s.demand_id = mate_demand.demand_id "
                    + "AND s.user_id = {0} AND s.audit_status IN (0, 1) AND s.deleted = b'0')", viewerId);
        }
        wrapper.orderByDesc(MateDemandDO::getDemandId);
        return selectListLimitN(wrapper, limit);
    }

    /**
     * 占一个名额（CAS）：只有"仍在招募中且没满"才成功。
     * 返回 0 说明并发下已经被别人抢完，调用方按"已满员"处理即可。
     */
    @Update("UPDATE mate_demand SET joined_count = joined_count + 1 "
            + "WHERE demand_id = #{demandId} AND status = 2 AND joined_count < need_count AND deleted = b'0'")
    int increaseJoinedIfRoom(@Param("demandId") Long demandId);

    /** 满员即成团：状态 2 -&gt; 3，条件不满足时返回 0（幂等） */
    @Update("UPDATE mate_demand SET status = 3 "
            + "WHERE demand_id = #{demandId} AND status = 2 AND joined_count >= need_count AND deleted = b'0'")
    int markFormedIfFull(@Param("demandId") Long demandId);

    /** 取消参与后名额回流，发起者本人那一个名额不算在内（joined_count 最小为 1） */
    @Update("UPDATE mate_demand SET joined_count = GREATEST(joined_count - 1, 1) "
            + "WHERE demand_id = #{demandId} AND joined_count > 1 AND deleted = b'0'")
    int decreaseJoined(@Param("demandId") Long demandId);
}
