package cn.iocoder.yudao.module.mate.enums.goods;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 二手交付方式。快递必须有物流公司与运单号，面交不需要；
 * 两种方式在进度上不同：快递走 已发货 → 运输中 → 已签收，面交直接 已交付 → 待买家确认。
 */
@Getter
@AllArgsConstructor
public enum GoodsDeliveryTypeEnum {

    EXPRESS(1, "快递"),
    FACE_TO_FACE(2, "面交");

    private final Integer type;
    private final String name;

    public static GoodsDeliveryTypeEnum of(Integer type) {
        return Arrays.stream(values()).filter(e -> Objects.equals(e.type, type)).findFirst().orElse(null);
    }

    /** 未显式传交付方式时的兜底：有运单号按快递，否则按面交 */
    public static Integer infer(String trackingNo) {
        return trackingNo == null || trackingNo.isBlank() ? FACE_TO_FACE.type : EXPRESS.type;
    }
}
