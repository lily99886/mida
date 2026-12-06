package cn.iocoder.yudao.module.mate.dal.dataobject.match;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("mate_demand")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MateDemandDO extends BaseDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long demandId;
    private Long publisherId;
    private String activityType;
    private String title;
    private String description;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String locationName;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String cityCode;
    private Integer needCount;
    private Integer joinedCount;
    private Integer genderLimit;
    private Integer authLimit;
    private Integer feeMode;
    /**
     * 参与方式：1 报名审核（发起者逐个通过）2 直接参与拼单（先到先得，满员自动成团）
     * 见 DemandJoinModeEnum
     */
    private Integer joinMode;
    /** 状态见 DemandStatusEnum */
    private Integer status;
    /** 管理员驳回原因：仅 REJECTED(7) 时有值，修改重提后清空 */
    private String rejectReason;
    /** 0未提醒 1已提醒（到期仍没人拼 / 快到开始时间还没成团），避免定时任务重复推送 */
    private Integer remindFlag;
}
