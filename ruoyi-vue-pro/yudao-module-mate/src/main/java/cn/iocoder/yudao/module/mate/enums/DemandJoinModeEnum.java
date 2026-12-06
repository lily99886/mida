package cn.iocoder.yudao.module.mate.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 需求参与方式。
 *
 * <p>原实现只有“报名 → 发起者审核”一条路，适合运动/吃饭这类要先看人的场景；
 * 拼单/团购要求先到先得，等人逐个审核名额早就被抢完了，所以单独抽一个参与方式。</p>
 */
@Getter
@AllArgsConstructor
public enum DemandJoinModeEnum {

    /** 报名审核：提交后待审核，发起者通过才占名额（原有行为） */
    AUDIT(1, "报名审核"),
    /** 直接参与：校验资格与名额后立即占位，满员自动成团 */
    DIRECT(2, "直接参与");

    private final int mode;
    private final String name;

    public static boolean isDirect(Integer mode) {
        return mode != null && mode == DIRECT.mode;
    }

    public static boolean isValid(Integer mode) {
        return mode != null && (mode == AUDIT.mode || mode == DIRECT.mode);
    }
}
