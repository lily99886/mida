package cn.iocoder.yudao.module.mate.enums.goods;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 二手订单物流节点。与订单状态机分开：状态决定"能不能继续操作"，节点决定"给用户看到哪一步"。
 * 顺序即展示顺序，前端 progress 直接按枚举顺序渲染。
 */
@Getter
@AllArgsConstructor
public enum GoodsTrackNodeEnum {

    WAIT_SHIP(10, "待发货"),
    SHIPPED(20, "已发货"),
    IN_TRANSIT(30, "运输中"),
    RECEIVED(40, "已签收"),
    FINISHED(50, "交易完成"),
    CANCELLED(60, "已取消");

    private final Integer node;
    private final String title;

    public static GoodsTrackNodeEnum of(Integer node) {
        return Arrays.stream(values()).filter(e -> Objects.equals(e.node, node)).findFirst().orElse(null);
    }

    /** 前端进度条固定展示的五个正向节点（取消是旁路，不占进度位） */
    public static java.util.List<GoodsTrackNodeEnum> progressNodes() {
        return java.util.List.of(WAIT_SHIP, SHIPPED, IN_TRANSIT, RECEIVED, FINISHED);
    }
}
