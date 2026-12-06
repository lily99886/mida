package cn.iocoder.yudao.module.mate.enums.audit;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 审批业务类型。字符串编码落库，前端与管理端按同一个值过滤，避免数字枚举在不同业务里各表各义。
 */
@Getter
@AllArgsConstructor
public enum AuditBizTypeEnum {

    GOODS("goods", "闲置物品"),
    AUTH("auth", "实名认证"),
    REPORT("report", "举报"),
    DEMAND("demand", "搭子需求");

    private final String type;
    private final String name;

    public static AuditBizTypeEnum of(String type) {
        for (AuditBizTypeEnum e : values()) {
            if (e.type.equals(type)) {
                return e;
            }
        }
        return null;
    }

    public static boolean isValid(String type) {
        return of(type) != null;
    }
}
