package cn.iocoder.yudao.module.mate.dal.dataobject.risk;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

/**
 * 用户处置流水：管理端每次封禁 / 解封 / 限制发言 / 限制交易 / 举报查实都记一条。
 *
 * <p>{@code risk_blacklist} 只保留"当前状态"，解封行会被物理删除；
 * 这张表是不可变审计日志，"点查看能看到管理员处理结果"靠它。
 */@TableName("risk_disposition")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RiskDispositionDO extends BaseDO {

    /** 1 账号封禁 / 2 解封 / 3 限制发言 / 4 限制交易 */
    public static final int ACTION_BAN = 1;
    public static final int ACTION_UNBAN = 2;
    public static final int ACTION_LIMIT_SPEAK = 3;
    public static final int ACTION_LIMIT_TRADE = 4;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 被处置用户 */
    private Long userId;
    private Integer action;
    private String reason;
    /** 操作人（后台账号） */
    private Long operatorId;
    private String operatorName;
}
