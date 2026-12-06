package cn.iocoder.yudao.module.mate.service.goods;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsItemDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderDO;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsItemMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsOrderMapper;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.enums.audit.AuditStatusEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsOrderStatusEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsStatusEnum;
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
        return new OrderResult(orderNo, GoodsOrderStatusEnum.PAID.getStatus(), order.getAmount(),
                order.getPayDeadline());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer ship(Long sellerId, String orderNo) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null || !Objects.equals(order.getSellerId(), sellerId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.DELIVERED.getStatus())) {
            return GoodsOrderStatusEnum.DELIVERED.getStatus(); // 幂等
        }
        if (!GoodsOrderStatusEnum.canTransition(order.getStatus(), GoodsOrderStatusEnum.DELIVERED.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID); // 未支付不能发货
        }
        if (goodsOrderMapper.markDelivered(order.getOrderId()) == 0) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        return GoodsOrderStatusEnum.DELIVERED.getStatus();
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
    public CursorPage<OrderItem> myOrders(Long userId, Integer role, String cursor, int size) {
        int pageSize = size <= 0 ? 20 : Math.min(size, MAX_PAGE_SIZE);
        Long beforeId = parseCursor(cursor);
        List<GoodsOrderDO> rows = new ArrayList<>(
                goodsOrderMapper.selectMyOrders(userId, role, beforeId, pageSize + 1));
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }
        String nextCursor = hasMore ? String.valueOf(rows.get(rows.size() - 1).getOrderId()) : null;
        return new CursorPage<>(rows.stream()
                .map(o -> new OrderItem(o.getOrderId(), o.getOrderNo(), o.getGoodsId(), o.getBuyerId(),
                        o.getSellerId(), o.getAmount(), o.getStatus(), o.getPayDeadline(),
                        o.getPaidAt(), o.getCreateTime()))
                .toList(), nextCursor, hasMore);
    }

    // ========== 内部方法 ==========

    @Override
    public OrderItem getOrder(Long userId, Long orderId) {
        GoodsOrderDO order = goodsOrderMapper.selectById(orderId);
        if (order == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        assertParticipant(order, userId);
        return toOrderItem(order);
    }

    @Override
    public OrderItem getOrderByNo(Long userId, String orderNo) {
        GoodsOrderDO order = goodsOrderMapper.selectByNo(orderNo);
        if (order == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        assertParticipant(order, userId);
        return toOrderItem(order);
    }

    private void assertParticipant(GoodsOrderDO order, Long userId) {
        if (!Objects.equals(order.getBuyerId(), userId) && !Objects.equals(order.getSellerId(), userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
    }

    private OrderItem toOrderItem(GoodsOrderDO o) {
        return new OrderItem(o.getOrderId(), o.getOrderNo(), o.getGoodsId(), o.getBuyerId(),
                o.getSellerId(), o.getAmount(), o.getStatus(), o.getPayDeadline(),
                o.getPaidAt(), o.getCreateTime());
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
