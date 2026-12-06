package cn.iocoder.yudao.module.mate.enums.audit;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 统一审批状态机。三种业务（闲置发布 / 实名认证 / 举报）共用同一套口径：
 * 0 待审批 → 1 已通过 / 2 已驳回；2 已驳回 → 0 待审批（修改后重新提交）。
 *
 * <p>非法跃迁一律 2002（{@code RESOURCE_STATUS_INVALID}）。"已通过"是终态，
 * 不允许再被驳回或重复通过——审核按钮连点第二下应当报状态不合法，而不是覆盖第一次结论。
 */
@Getter
@AllArgsConstructor
public enum AuditStatusEnum {

    PENDING(0, "待审批"),
    APPROVED(1, "已通过"),
    REJECTED(2, "已驳回");

    private static final Map<Integer, Set<Integer>> TRANSITIONS = Map.of(
            0, Set.of(1, 2),
            1, Set.of(),
            2, Set.of(0)
    );

    private final Integer status;
    private final String name;

    public static AuditStatusEnum of(Integer status) {
        return Arrays.stream(values()).filter(e -> Objects.equals(e.status, status)).findFirst().orElse(null);
    }

    public static boolean canTransition(Integer from, Integer to) {
        return TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }
}
