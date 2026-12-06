package cn.iocoder.yudao.module.mate.dal.dataobject.goods;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 二手订单物流轨迹 DO。
 *
 * 一笔订单每个节点只落一行（uk_order_node 兜底），节点只增不改：
 * 10待发货 → 20已发货 → 30运输中 → 40已签收 → 50交易完成，取消则是 60。
 * 页面上的进度条直接按这些行渲染，不再靠订单状态反推，避免"已发货但没有任何时间点"。
 */
@TableName("goods_order_track")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoodsOrderTrackDO extends BaseDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long trackId;
    private Long orderId;
    private String orderNo;
    /** 见 GoodsTrackNodeEnum：10/20/30/40/50/60 */
    private Integer node;
    private String title;
    private String content;
    private LocalDateTime happenTime;
}
