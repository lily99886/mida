package cn.iocoder.yudao.module.mate.service.goods;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsItemDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderTrackDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsItemMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsOrderMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsOrderTrackMapper;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.enums.audit.AuditStatusEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsDeliveryTypeEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsOrderStatusEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsStatusEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsTrackNodeEnum;
import cn.iocoder.yudao.module.mate.event.GoodsSoldEvent;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import cn.iocoder.yudao.module.mate.service.risk.SensitiveWordService;
import jakarta.annotation.Resource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.AUTH_LEVEL_INSUFFICIENT;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.CONTENT_AUDIT_HIT;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PARAM_INVALID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PAY_ORDER_EXPIRED;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PAY_ORDER_PAID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.RESOURCE_OWNER_MISMATCH;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.RESOURCE_STATUS_INVALID;

/**
 * M7 二手实现。
 *
 * 并发控制：下单先读 version，再用 lock 的 WHERE status=0 AND version=? 抢占；
 * 影响 0 行说明商品已被别人锁定（不是余额/网络问题），按"已售出"返回 2002，不重试、不覆盖。
 *
 * 资金闭环：下单不扣钱，只有支付中心校验过支付密码后才会调 {@link #payOrder}；
 * 取消/超时都要求把商品从"已锁定"放回"在售"，否则商品会被一个没付款的订单永久锁死。
 */
@Service
@Validated
public class GoodsServiceImpl implements GoodsService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int TITLE_MAX = 60;
    private static final int CATEGORY_MAX = 16;
    private static final int DESC_MAX = 1000;
    /** 下单后必须在这个时间内完成支付，否则订单关闭、商品放回在售 */
    private static final int PAY_TIMEOUT_MINUTES = 3;
    /** 成色取值白名单，与前端发布页选项一致 */
    private static final Set<String> CONDITIONS = Set.of("全新", "九成新", "七成新", "有使用痕迹");

    @Resource
    private GoodsItemMapper goodsItemMapper;
    @Resource
    private GoodsOrderMapper goodsOrderMapper;
    @Resource
    private GoodsOrderTrackMapper goodsOrderTrackMapper;
    @Resource
    private SysUserMapper sysUserMapper;
    @Resource
    private GoodsOrderNotifier goodsOrderNotifier;
    @Resource
    private AuthService authService;
    @Resource
    private SensitiveWordService sensitiveWordService;
    @Resource
    private AuditService auditService;
    @Resource
    private ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long publish(Long sellerId, PublishCmd cmd) {
        // 挂售需 L2（实名通过即可发布）；服务层再守一道，防止内部调用绕过 Controller 切面
        assertLevel(sellerId, 2);
        validatePublish(cmd);
        assertContentPass(cmd.title());
        assertContentPass(cmd.description());

        GoodsItemDO goods = GoodsItemDO.builder()
                .sellerId(sellerId)
                .title(cmd.title())
                .category(cmd.category())
                .price(cmd.price().setScale(2, RoundingMode.HALF_UP))
                .originalPrice(cmd.originalPrice() == null ? null
                        : cmd.originalPrice().setScale(2, RoundingMode.HALF_UP))
                .itemCondition(cmd.itemCondition())
                .cityCode(cmd.cityCode())
                .description(cmd.description())
                // 没传图也要能发：卡片降级为纯文字展示，不因为没有图就拒发
                .images(cmd.images() == null ? List.of() : cmd.images())
                .status(GoodsStatusEnum.ON_SALE.getStatus())
                // 发布即待审批：审批通过前不出现在列表/详情，也不能被下单
                .auditStatus(AuditStatusEnum.PENDING.getStatus())
                .viewCount(0)
                .version(0)
                .build();
        goodsItemMapper.insert(goods);
        auditService.submit(AuditBizTypeEnum.GOODS.getType(), goods.getGoodsId(), sellerId,
                "闲置：" + goods.getTitle(), summaryOf(goods));
        return goods.getGoodsId();
    }

    @Override
    public CursorPage<GoodsItem> list(ListCmd cmd) {
        int pageSize = cmd.size() == null || cmd.size() <= 0 ? 20 : Math.min(cmd.size(), MAX_PAGE_SIZE);
        String sort = StrUtil.blankToDefault(cmd.sort(), "latest");
        BigDecimal cursorPrice = null;
        Long cursorId = null;
        if (StrUtil.isNotBlank(cmd.cursor())) {
            // 价格排序游标形如 "25.50_1999"，默认排序游标就是商品 ID
            if ("priceAsc".equals(sort) || "priceDesc".equals(sort)) {
                String[] parts = cmd.cursor().split("_");
                if (parts.length != 2) {
                    throw exception(PARAM_INVALID);
                }
                try {
                    cursorPrice = new BigDecimal(parts[0]);
                    cursorId = Long.valueOf(parts[1]);
                } catch (NumberFormatException ex) {
                    throw exception(PARAM_INVALID);
                }
            } else {
                try {
                    cursorId = Long.valueOf(cmd.cursor());
                } catch (NumberFormatException ex) {
                    throw exception(PARAM_INVALID);
                }
            }
        }
        List<GoodsItemDO> rows = new ArrayList<>(goodsItemMapper.selectOnSale(
                StrUtil.emptyToNull(cmd.category()), StrUtil.emptyToNull(cmd.cityCode()),
                StrUtil.emptyToNull(cmd.keyword()), cmd.mineUserId(), sort,
                cursorPrice, cursorId, pageSize + 1));
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }
        String nextCursor = null;
        if (hasMore) {
            GoodsItemDO last = rows.get(rows.size() - 1);
            nextCursor = ("priceAsc".equals(sort) || "priceDesc".equals(sort))
                    ? last.getPrice().toPlainString() + "_" + last.getGoodsId()
                    : String.valueOf(last.getGoodsId());
        }
        return new CursorPage<>(toItems(rows), nextCursor, hasMore);
    }

    @Override
    public GoodsItem get(Long goodsId, Long viewerId) {
        GoodsItemDO goods = goodsItemMapper.selectById(goodsId);
        if (goods == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        boolean approved = Objects.equals(goods.getAuditStatus(), AuditStatusEnum.APPROVED.getStatus());
        // 审批通过前对外不可见：他人访问待审批/已驳回的商品按"资源不存在"处理，不泄露存在性
        if (!approved && !Objects.equals(goods.getSellerId(), viewerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (approved) {
            // 浏览量失败不影响详情返回：统计是旁路，不该把正常浏览打成 500
            try {
                goodsItemMapper.incrementView(goodsId);
            } catch (RuntimeException ignored) {
                // ignore
            }
        }
        return toItems(List.of(goods)).get(0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long update(Long sellerId, Long goodsId, PublishCmd cmd) {
        assertLevel(sellerId, 2);
        validatePublish(cmd);
        assertContentPass(cmd.title());
        assertContentPass(cmd.description());
        GoodsItemDO goods = goodsItemMapper.selectById(goodsId);
        if (goods == null || !Objects.equals(goods.getSellerId(), sellerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (!Objects.equals(goods.getStatus(), GoodsStatusEnum.ON_SALE.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID); // 已锁定/售出/下架的不能改
        }
        if (Objects.equals(goods.getAuditStatus(), AuditStatusEnum.APPROVED.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID); // 已通过的要改请下架后重新发布
        }
        GoodsItemDO update = GoodsItemDO.builder()
                .goodsId(goodsId)
                .title(cmd.title())
                .category(cmd.category())
                .price(cmd.price().setScale(2, RoundingMode.HALF_UP))
                .originalPrice(cmd.originalPrice() == null ? null
                        : cmd.originalPrice().setScale(2, RoundingMode.HALF_UP))
                .itemCondition(cmd.itemCondition())
                .cityCode(cmd.cityCode())
                .description(cmd.description())
                .images(cmd.images() == null ? List.of() : cmd.images())
                .auditStatus(AuditStatusEnum.PENDING.getStatus())
                .build();
        goodsItemMapper.updateById(update);
        String title = "闲置：" + cmd.title();
        String detail = summaryOf(update);
        if (Objects.equals(goods.getAuditStatus(), AuditStatusEnum.REJECTED.getStatus())) {
            // 驳回后修改重提：审批单回到待审批，旧驳回原因/审批时间一并清空
            auditService.resubmitByBiz(AuditBizTypeEnum.GOODS.getType(), goodsId);
        }
        auditService.updateSummary(AuditBizTypeEnum.GOODS.getType(), goodsId, title, detail);
        return goodsId;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void review(Long goodsId, Integer action, String reason, Long auditorId, String auditorName) {
        if (action == null || (action != 1 && action != 2)) {
            throw exception(PARAM_INVALID);
        }
        GoodsItemDO goods = goodsItemMapper.selectById(goodsId);
        if (goods == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (!Objects.equals(goods.getAuditStatus(), AuditStatusEnum.PENDING.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID); // 只能审批待审批的，重复审批/已驳回重审都不允许
        }
        if (action == 1) {
            auditService.approveByBiz(AuditBizTypeEnum.GOODS.getType(), goodsId, auditorId, auditorName);
        } else {
            auditService.rejectByBiz(AuditBizTypeEnum.GOODS.getType(), goodsId, reason, auditorId, auditorName);
        }
        GoodsItemDO update = new GoodsItemDO();
        update.setGoodsId(goodsId);
        update.setAuditStatus(action == 1 ? AuditStatusEnum.APPROVED.getStatus()
                : AuditStatusEnum.REJECTED.getStatus());
        goodsItemMapper.updateById(update);
    }

    @Override
    public Integer offShelf(Long sellerId, Long goodsId) {
        GoodsItemDO goods = goodsItemMapper.selectById(goodsId);
        if (goods == null || !Objects.equals(goods.getSellerId(), sellerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(goods.getStatus(), GoodsStatusEnum.OFF.getStatus())) {
            return GoodsStatusEnum.OFF.getStatus(); // 幂等
        }
        if (!GoodsStatusEnum.canTransition(goods.getStatus(), GoodsStatusEnum.OFF.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        if (goodsItemMapper.offShelf(goodsId, sellerId) == 0) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        return GoodsStatusEnum.OFF.getStatus();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void takedown(Long goodsId, String reason) {
        GoodsItemDO goods = goodsItemMapper.selectById(goodsId);
        if (goods == null) {
            return; // 已被卖家删除，幂等返回
        }
        goodsItemMapper.takedown(goodsId);
        // 锁货中的待支付订单必须关闭，否则买家还能对着下架商品付款
        for (GoodsOrderDO order : goodsOrderMapper.selectWaitingByGoods(goodsId)) {
            goodsOrderMapper.cancel(order.getOrderId(),
                    StrUtil.blankToDefault(reason, "商品被平台下架"));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderResult createOrder(Long buyerId, Long goodsId, String idempotencyKey) {
        if (StrUtil.isBlank(idempotencyKey)) {
            throw exception(PARAM_INVALID);
        }
        assertLevel(buyerId, 2);
        GoodsItemDO goods = goodsItemMapper.selectById(goodsId);
        if (goods == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(goods.getSellerId(), buyerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        // 审批通过前不能下单：商品可能还没对外展示，不能先锁走再等审核
        if (!Objects.equals(goods.getAuditStatus(), AuditStatusEnum.APPROVED.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        String orderNo = buildOrderNo(buyerId, idempotencyKey);
        GoodsOrderDO existing = goodsOrderMapper.selectByNo(orderNo);
        if (existing != null) {
            return toResult(existing);
        }
        if (!Objects.equals(goods.getStatus(), GoodsStatusEnum.ON_SALE.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        // B-10 决策：不再限制"买家只能有一个进行中订单"，防刷单由下面的商品乐观锁承担
        // （同一件商品只能被一个人锁走），买家可以同时买多件不同商品。
        // 乐观锁抢货：0 行即已被别人买走
        if (goodsItemMapper.lock(goodsId, goods.getVersion()) == 0) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        GoodsOrderDO order = GoodsOrderDO.builder()
                .orderNo(orderNo)
                .goodsId(goodsId)
                .buyerId(buyerId)
                .sellerId(goods.getSellerId())
                .amount(goods.getPrice())
                .status(GoodsOrderStatusEnum.WAIT_PAY.getStatus())
                .payDeadline(LocalDateTime.now().plusMinutes(PAY_TIMEOUT_MINUTES))
                .build();
        try {
            goodsOrderMapper.insert(order);
        } catch (DuplicateKeyException ex) {
            GoodsOrderDO duplicated = goodsOrderMapper.selectByNo(orderNo);
            return toResult(duplicated);
        }
        return toResult(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderResult payOrder(Long userId, String orderNo, String payNo) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null || !Objects.equals(order.getBuyerId(), userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.COMPLETED.getStatus())
                || Objects.equals(order.getStatus(), GoodsOrderStatusEnum.PAID.getStatus())
                || Objects.equals(order.getStatus(), GoodsOrderStatusEnum.DELIVERED.getStatus())) {
            throw exception(PAY_ORDER_PAID); // 已支付过，不允许重复付款
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.TIMEOUT.getStatus())) {
            throw exception(PAY_ORDER_EXPIRED);
        }
        if (!Objects.equals(order.getStatus(), GoodsOrderStatusEnum.WAIT_PAY.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        // 支付中心负责校验支付密码，这里再兜一次截止时间：过期单不允许补付
        if (order.getPayDeadline() != null && LocalDateTime.now().isAfter(order.getPayDeadline())) {
            goodsOrderMapper.closeTimeout(order.getOrderId());
            goodsItemMapper.release(order.getGoodsId());
            throw exception(PAY_ORDER_EXPIRED);
        }
        if (goodsOrderMapper.markPaid(order.getOrderId(), payNo) == 0) {
            throw exception(PAY_ORDER_PAID);
        }
        // 付款成功即对卖家可见：落一条"待发货"节点，并主动发消息提醒，避免"买家买完了卖家不知道"
        insertTrack(order, GoodsTrackNodeEnum.WAIT_SHIP, "买家已付款，等待卖家发货", LocalDateTime.now());
        notifySellerOnPaid(order);
        return new OrderResult(orderNo, GoodsOrderStatusEnum.PAID.getStatus(), order.getAmount(),
                order.getPayDeadline());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer ship(Long sellerId, String orderNo) {
        // 旧签名没有物流信息：按面交处理，保持历史调用（老前端/旧用例）行为不变
        return ship(sellerId, orderNo, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer ship(Long sellerId, String orderNo, ShipCmd cmd) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null || !Objects.equals(order.getSellerId(), sellerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.DELIVERED.getStatus())) {
            // 幂等：重复发货不再改写物流信息，否则买家看到的单号会被后一次覆盖
            return GoodsOrderStatusEnum.DELIVERED.getStatus();
        }
        if (!GoodsOrderStatusEnum.canTransition(order.getStatus(), GoodsOrderStatusEnum.DELIVERED.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID); // 未支付不能发货
        }
        ShipCmd ship = normalizeShip(cmd);
        if (goodsOrderMapper.markShipped(order.getOrderId(), ship.deliveryType(),
                ship.shipCompany(), ship.trackingNo()) == 0) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        LocalDateTime now = LocalDateTime.now();
        GoodsItemDO goods = goodsItemMapper.selectById(order.getGoodsId());
        if (Objects.equals(ship.deliveryType(), GoodsDeliveryTypeEnum.EXPRESS.getType())) {
            String express = ship.shipCompany() + " " + ship.trackingNo();
            insertTrack(order, GoodsTrackNodeEnum.SHIPPED, "卖家已发货：" + express, now);
            insertTrack(order, GoodsTrackNodeEnum.IN_TRANSIT, "包裹已揽收，正在运输中", now);
        } else {
            insertTrack(order, GoodsTrackNodeEnum.SHIPPED, "卖家已当面交付，等待买家确认", now);
        }
        // 提醒买家：发货才算真正开始等收货，没有这条消息买家只会反复刷详情页
        String title = goods == null ? "你买的闲置" : "「" + goods.getTitle() + "」";
        String text = Objects.equals(ship.deliveryType(), GoodsDeliveryTypeEnum.EXPRESS.getType())
                ? "卖家已发货" + title + "，" + ship.shipCompany() + " 运单号 " + ship.trackingNo() + "，收到后请确认收货"
                : "卖家已当面交付" + title + "，确认没问题后请点确认收货";
        goodsOrderNotifier.notifyEvent(sellerId, order.getBuyerId(), text, "goods-shipped-" + orderNo);
        return GoodsOrderStatusEnum.DELIVERED.getStatus();
    }

    @Override
    public List<TrackItem> listTracks(Long userId, String orderNo) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        assertParticipant(order, userId);
        List<GoodsOrderTrackDO> rows = goodsOrderTrackMapper.selectByOrder(order.getOrderId());
        if (!rows.isEmpty()) {
            return rows.stream()
                    .map(t -> new TrackItem(t.getNode(), t.getTitle(), t.getContent(), t.getHappenTime()))
                    .toList();
        }
        // 历史订单没有轨迹行：按订单字段兜底还原，保证进度条不空
        return synthesizeTracks(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer receipt(Long buyerId, String orderNo) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null || !Objects.equals(order.getBuyerId(), buyerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.COMPLETED.getStatus())) {
            return GoodsOrderStatusEnum.COMPLETED.getStatus(); // 幂等
        }
        if (!GoodsOrderStatusEnum.canTransition(order.getStatus(), GoodsOrderStatusEnum.COMPLETED.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        if (goodsOrderMapper.complete(order.getOrderId()) == 0) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        goodsItemMapper.markSold(order.getGoodsId());
        LocalDateTime now = LocalDateTime.now();
        insertTrack(order, GoodsTrackNodeEnum.RECEIVED, "买家已确认收货", now);
        insertTrack(order, GoodsTrackNodeEnum.FINISHED, "交易完成", now);
        GoodsItemDO goods = goodsItemMapper.selectById(order.getGoodsId());
        goodsOrderNotifier.notifyEvent(buyerId, order.getSellerId(),
                "买家已确认收货，" + (goods == null ? "闲置" : "「" + goods.getTitle() + "」")
                        + "交易完成，货款已结算给你",
                "goods-finished-" + orderNo);
        eventPublisher.publishEvent(new GoodsSoldEvent(order.getGoodsId(), order.getOrderId(),
                order.getSellerId(), order.getBuyerId(), order.getAmount()));
        return GoodsOrderStatusEnum.COMPLETED.getStatus();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer cancel(Long buyerId, String orderNo, String reason) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null || !Objects.equals(order.getBuyerId(), buyerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.CANCELLED.getStatus())) {
            return GoodsOrderStatusEnum.CANCELLED.getStatus(); // 幂等
        }
        if (!GoodsOrderStatusEnum.canTransition(order.getStatus(), GoodsOrderStatusEnum.CANCELLED.getStatus())) {
            // 已支付订单不允许取消（只能走收货），避免付了钱又退款的口子
            throw exception(RESOURCE_STATUS_INVALID);
        }
        if (goodsOrderMapper.cancel(order.getOrderId(), StrUtil.blankToDefault(reason, "买家取消")) == 0) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        insertTrack(order, GoodsTrackNodeEnum.CANCELLED,
                StrUtil.blankToDefault(reason, "买家取消"), LocalDateTime.now());
        goodsItemMapper.release(order.getGoodsId());
        return GoodsOrderStatusEnum.CANCELLED.getStatus();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int closeTimeoutOrders() {
        List<GoodsOrderDO> candidates = goodsOrderMapper.selectTimeoutCandidates(LocalDateTime.now(), 200);
        int closed = 0;
        for (GoodsOrderDO order : candidates) {
            if (goodsOrderMapper.closeTimeout(order.getOrderId()) == 0) {
                continue; // 期间被支付/取消，跳过
            }
            goodsItemMapper.release(order.getGoodsId());
            closed++;
        }
        return closed;
    }

    @Override
    public CursorPage<OrderItem> myOrders(Long userId, Integer role, Integer status, String cursor, int size) {
        int pageSize = size <= 0 ? 20 : Math.min(size, MAX_PAGE_SIZE);
        Long beforeId = parseCursor(cursor);
        List<GoodsOrderDO> rows = new ArrayList<>(
                goodsOrderMapper.selectMyOrders(userId, role, status, beforeId, pageSize + 1));
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }
        String nextCursor = hasMore ? String.valueOf(rows.get(rows.size() - 1).getOrderId()) : null;
        return new CursorPage<>(toOrderItems(rows), nextCursor, hasMore);
    }

    // ========== 内部方法 ==========

    @Override
    public Long countToShip(Long sellerId) {
        Long count = goodsOrderMapper.countToShip(sellerId);
        return count == null ? 0L : count;
    }

    @Override
    public OrderItem getOrder(Long userId, Long orderId) {
        GoodsOrderDO order = goodsOrderMapper.selectById(orderId);
        if (order == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        assertParticipant(order, userId);
        return toOrderItems(List.of(order)).get(0);
    }

    @Override
    public OrderItem getOrderByNo(Long userId, String orderNo) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        assertParticipant(order, userId);
        return toOrderItems(List.of(order)).get(0);
    }

    private void assertParticipant(GoodsOrderDO order, Long userId) {
        if (!Objects.equals(order.getBuyerId(), userId) && !Objects.equals(order.getSellerId(), userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
    }

    /**
     * 批量补订单的展示信息（商品标题/首图、买卖双方昵称）。
     *
     * 列表页只有 order 行，直接渲染会出现"闲置 #2129500034541666305 / 卖家 "这种半截卡片；
     * 这里按 goodsId、userId 各查一次批量补齐，避免 N+1。
     */
    private List<OrderItem> toOrderItems(List<GoodsOrderDO> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<Long, GoodsItemDO> goodsMap = new HashMap<>();
        List<Long> goodsIds = rows.stream().map(GoodsOrderDO::getGoodsId).filter(Objects::nonNull).distinct().toList();
        if (!goodsIds.isEmpty()) {
            for (GoodsItemDO goods : goodsItemMapper.selectBatchIds(goodsIds)) {
                goodsMap.put(goods.getGoodsId(), goods);
            }
        }
        Map<Long, SysUserDO> userMap = new HashMap<>();
        List<Long> userIds = new ArrayList<>();
        rows.forEach(r -> {
            if (r.getBuyerId() != null) {
                userIds.add(r.getBuyerId());
            }
            if (r.getSellerId() != null) {
                userIds.add(r.getSellerId());
            }
        });
        if (!userIds.isEmpty()) {
            for (SysUserDO user : sysUserMapper.selectByIdList(userIds.stream().distinct().toList())) {
                userMap.put(user.getUserId(), user);
            }
        }
        return rows.stream().map(o -> toOrderItem(o, goodsMap.get(o.getGoodsId()), userMap)).toList();
    }

    private OrderItem toOrderItem(GoodsOrderDO o, GoodsItemDO goods, Map<Long, SysUserDO> userMap) {
        SysUserDO buyer = userMap.get(o.getBuyerId());
        SysUserDO seller = userMap.get(o.getSellerId());
        String cover = goods == null || goods.getImages() == null || goods.getImages().isEmpty()
                ? null : goods.getImages().get(0);
        GoodsDeliveryTypeEnum delivery = GoodsDeliveryTypeEnum.of(o.getDeliveryType());
        return new OrderItem(o.getOrderId(), o.getOrderNo(), o.getGoodsId(),
                goods == null ? "闲置 #" + o.getGoodsId() : goods.getTitle(), cover,
                o.getBuyerId(), buyer == null ? "" : StrUtil.blankToDefault(buyer.getNickname(), ""),
                o.getSellerId(), seller == null ? "" : StrUtil.blankToDefault(seller.getNickname(), ""),
                o.getAmount(), o.getStatus(), o.getDeliveryType(), delivery == null ? null : delivery.getName(),
                o.getShipCompany(), o.getTrackingNo(), o.getPayDeadline(), o.getPaidAt(),
                o.getShippedAt(), o.getReceivedAt(), o.getCreateTime());
    }

    /** 幂等落节点：同一订单同一节点只写一行，重复发货/重复确认不产生重复轨迹 */
    private void insertTrack(GoodsOrderDO order, GoodsTrackNodeEnum node, String content, LocalDateTime happenTime) {
        if (goodsOrderTrackMapper.selectByOrderAndNode(order.getOrderId(), node.getNode()) != null) {
            return;
        }
        try {
            goodsOrderTrackMapper.insert(GoodsOrderTrackDO.builder()
                    .orderId(order.getOrderId())
                    .orderNo(order.getOrderNo())
                    .node(node.getNode())
                    .title(node.getTitle())
                    .content(content)
                    .happenTime(happenTime)
                    .build());
        } catch (DuplicateKeyException ex) {
            // 并发下唯一键兜底，已有节点就不重复写
        }
    }

    /** 历史订单（M16 之前）没有轨迹行时，按订单字段还原进度，前端不必为空态单独写分支 */
    private List<TrackItem> synthesizeTracks(GoodsOrderDO order) {
        List<TrackItem> items = new ArrayList<>();
        if (GoodsOrderStatusEnum.of(order.getStatus()) == null) {
            return items;
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.WAIT_PAY.getStatus())) {
            items.add(new TrackItem(GoodsTrackNodeEnum.WAIT_SHIP.getNode(), "待付款",
                    "订单已创建，等待买家付款", order.getCreateTime()));
            return items;
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.CANCELLED.getStatus())
                || Objects.equals(order.getStatus(), GoodsOrderStatusEnum.TIMEOUT.getStatus())) {
            items.add(new TrackItem(GoodsTrackNodeEnum.CANCELLED.getNode(), "已取消",
                    StrUtil.blankToDefault(order.getCancelReason(), "订单已关闭"), order.getFinishedAt()));
            return items;
        }
        items.add(new TrackItem(GoodsTrackNodeEnum.WAIT_SHIP.getNode(), "待发货",
                "买家已付款，等待卖家发货", order.getPaidAt() == null ? order.getCreateTime() : order.getPaidAt()));
        if (order.getShippedAt() != null) {
            String content = order.getShipCompany() == null
                    ? "卖家已交付" : order.getShipCompany() + " " + StrUtil.blankToDefault(order.getTrackingNo(), "");
            items.add(new TrackItem(GoodsTrackNodeEnum.SHIPPED.getNode(), "已发货", content, order.getShippedAt()));
            if (Objects.equals(order.getDeliveryType(), GoodsDeliveryTypeEnum.EXPRESS.getType())) {
                items.add(new TrackItem(GoodsTrackNodeEnum.IN_TRANSIT.getNode(), "运输中",
                        "包裹在途，等待买家确认", order.getShippedAt()));
            }
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.COMPLETED.getStatus())) {
            items.add(new TrackItem(GoodsTrackNodeEnum.RECEIVED.getNode(), "已签收", "买家已确认收货",
                    order.getReceivedAt()));
            items.add(new TrackItem(GoodsTrackNodeEnum.FINISHED.getNode(), "交易完成", "交易已完成",
                    order.getReceivedAt()));
        }
        return items;
    }

    private void notifySellerOnPaid(GoodsOrderDO order) {
        GoodsItemDO goods = goodsItemMapper.selectById(order.getGoodsId());
        String title = goods == null ? "闲置" : "「" + goods.getTitle() + "」";
        goodsOrderNotifier.notifyEvent(order.getBuyerId(), order.getSellerId(),
                "买家已拍下" + title + "并付款 ¥" + order.getAmount().toPlainString()
                        + "，订单号 " + order.getOrderNo() + "，请尽快发货",
                "goods-paid-" + order.getOrderNo());
    }

    /** 发货入参校验：快递必须给公司+运单号，面交不写物流；未传方式时按有无运单号推断 */
    private ShipCmd normalizeShip(ShipCmd cmd) {
        Integer type = cmd == null ? null : cmd.deliveryType();
        String company = cmd == null ? null : StrUtil.trimToNull(cmd.shipCompany());
        String trackingNo = cmd == null ? null : StrUtil.trimToNull(cmd.trackingNo());
        if (type == null) {
            type = GoodsDeliveryTypeEnum.infer(trackingNo);
        }
        if (GoodsDeliveryTypeEnum.of(type) == null) {
            throw exception(PARAM_INVALID);
        }
        if (Objects.equals(type, GoodsDeliveryTypeEnum.EXPRESS.getType())) {
            if (company == null || trackingNo == null
                    || company.length() > 32 || trackingNo.length() > 64) {
                throw exception(PARAM_INVALID); // 快递必须有物流公司和运单号，否则买家无从查件
            }
            return new ShipCmd(type, company, trackingNo);
        }
        return new ShipCmd(type, null, null);
    }

    @Override
    public List<GoodsItem> listOnSaleBySeller(Long sellerId, int limit) {
        int pageSize = limit <= 0 ? 10 : Math.min(limit, MAX_PAGE_SIZE);
        return toItems(goodsItemMapper.selectOnSaleBySeller(sellerId, pageSize));
    }

    private void assertLevel(Long userId, int required) {
        Integer level = authService.getAuthLevel(userId);
        if (level == null || level < required) {
            throw exception(AUTH_LEVEL_INSUFFICIENT);
        }
    }

    private void validatePublish(PublishCmd cmd) {
        if (cmd == null || StrUtil.isBlank(cmd.title()) || cmd.title().length() > TITLE_MAX
                || StrUtil.isBlank(cmd.category()) || cmd.category().length() > CATEGORY_MAX
                || cmd.price() == null || cmd.price().signum() <= 0
                || cmd.price().stripTrailingZeros().scale() > 2
                || (cmd.description() != null && cmd.description().length() > DESC_MAX)) {
            throw exception(PARAM_INVALID);
        }
        if (cmd.originalPrice() != null && cmd.originalPrice().compareTo(cmd.price()) < 0) {
            throw exception(PARAM_INVALID); // 原价不能低于售价
        }
        if (StrUtil.isNotBlank(cmd.itemCondition()) && !CONDITIONS.contains(cmd.itemCondition())) {
            throw exception(PARAM_INVALID);
        }
        if (StrUtil.isNotBlank(cmd.cityCode()) && !cmd.cityCode().matches("\\d{6}")) {
            throw exception(PARAM_INVALID);
        }
    }

    private void assertContentPass(String text) {
        if (StrUtil.isBlank(text)) {
            return;
        }
        if (SensitiveWordService.AuditResult.HIT.equals(sensitiveWordService.match(text).verdict())) {
            throw exception(CONTENT_AUDIT_HIT);
        }
    }

    private String buildOrderNo(Long buyerId, String idempotencyKey) {
        return "G" + DigestUtil.sha256Hex(buyerId + ":" + idempotencyKey).substring(0, 24).toUpperCase();
    }

    private Long parseCursor(String cursor) {
        if (StrUtil.isBlank(cursor)) {
            return null;
        }
        try {
            return Long.valueOf(cursor);
        } catch (NumberFormatException ex) {
            throw exception(PARAM_INVALID);
        }
    }

    /** 审批摘要：只放标题/分类/价格这类可公开信息，管理端不必再回查业务表 */
    private String summaryOf(GoodsItemDO goods) {
        return StrUtil.format("{} · {} · ¥{}", goods.getCategory(), goods.getItemCondition(), goods.getPrice());
    }

    private List<GoodsItem> toItems(List<GoodsItemDO> rows) {
        Set<Long> needAudit = rows.stream()
                .filter(g -> !Objects.equals(g.getAuditStatus(), AuditStatusEnum.APPROVED.getStatus()))
                .map(GoodsItemDO::getGoodsId)
                .collect(java.util.stream.Collectors.toSet());
        Map<Long, AuditTaskDO> tasks = needAudit.isEmpty() ? new HashMap<>()
                : auditService.mapByBiz(AuditBizTypeEnum.GOODS.getType(), needAudit);
        return rows.stream().map(g -> {
            AuditTaskDO task = tasks.get(g.getGoodsId());
            return new GoodsItem(g.getGoodsId(), g.getSellerId(), g.getTitle(), g.getCategory(),
                    g.getPrice(), g.getOriginalPrice(), g.getItemCondition(), g.getCityCode(),
                    g.getDescription(), g.getImages(), g.getStatus(), g.getAuditStatus(),
                    task == null ? null : task.getRejectReason(),
                    task == null ? null : task.getAuditTime(),
                    g.getViewCount(), g.getCreateTime());
        }).toList();
    }

    private OrderResult toResult(GoodsOrderDO order) {
        return new OrderResult(order.getOrderNo(), order.getStatus(), order.getAmount(), order.getPayDeadline());
    }
}
