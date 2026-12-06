package cn.iocoder.yudao.module.mate.dal.dataobject.audit;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * 统一审批单。一条业务申请对应一行，(biz_type, biz_id) 唯一。
 *
 * <p>驳回后重新提交复用本行（{@link #resubmit}），把 status 拉回 0 并清空
 * {@code rejectReason/auditTime/auditor}，所以用户端永远不会同时看到"待审批"和旧驳回原因。
 * {@code submitCount} 记提交次数，管理端能看出这是一次重提而不是原始申请。
 */
@TableName("audit_task")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditTaskDO extends BaseDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** goods / auth / report */
    private String bizType;
    private Long bizId;
    private Long applicantId;
    private String title;
    /** 审批台摘要，已脱敏；不存证件原件 */
    private String detail;
    /** 0待审批 1已通过 2已驳回 */
    private Integer status;
    private String rejectReason;
    private LocalDateTime auditTime;
    private Long auditorId;
    private String auditorName;
    private Integer submitCount;
}
