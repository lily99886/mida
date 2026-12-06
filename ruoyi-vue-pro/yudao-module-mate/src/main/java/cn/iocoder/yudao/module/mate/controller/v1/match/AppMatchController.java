package cn.iocoder.yudao.module.mate.controller.v1.match;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateMatchDO;
import cn.iocoder.yudao.module.mate.framework.auth.RequireAuthLevel;
import cn.iocoder.yudao.module.mate.service.match.MatchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PARAM_INVALID;

@Tag(name = "用户端 - 匹配与附近")
@RestController
@RequestMapping("/api/v1/matches")
@Validated
public class AppMatchController {

    @Resource
    private MatchService matchService;

    @Schema(name = "MatchLocationReqVO")
    public record LocationReqVO(@NotNull Double longitude, @NotNull Double latitude, @NotNull String cityCode) {}
    public record SwipeReqVO(@NotNull Long targetId, @NotNull Integer action) {}
    public record SwipeRespVO(Boolean matched, Long matchId, Long sessionId) {}

    public record MatchVO(Long matchId, Long userId, String nickname, String avatarUrl, Integer authLevel,
                          Integer schoolId, Long sessionId, Integer source, LocalDateTime createdAt) {}

    public record MatchListVO(List<MatchVO> list, String nextCursor, boolean hasMore, Integer remainQuota) {}

    @PostMapping("/location")
    @Operation(summary = "上报定位")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> location(@Valid @RequestBody LocationReqVO reqVO) {
        matchService.reportLocation(SecurityFrameworkUtils.getLoginUserId(),
                reqVO.longitude(), reqVO.latitude(), reqVO.cityCode());
        return success(true);
    }

    @GetMapping("/nearby")
    @Operation(summary = "附近的人（指定坐标）")
    @RequireAuthLevel(2)
    public CommonResult<List<MatchService.NearbyUser>> nearby(@RequestParam(required = false) String cityCode,
                                                              @RequestParam(required = false) Double longitude,
                                                              @RequestParam(required = false) Double latitude,
                                                              @RequestParam(required = false) Double radius) {
        // 三个必填项都不加 required=true：Spring 只报第一个缺失项，调用方得补一个试一次（缺陷 P1-4）。
        // 这里一次收齐全部缺失/越界项，按契约 1001 返回，客户端改一轮就能通过。
        List<String> missing = new ArrayList<>();
        if (StrUtil.isBlank(cityCode)) {
            missing.add("cityCode");
        }
        if (longitude == null) {
            missing.add("longitude");
        }
        if (latitude == null) {
            missing.add("latitude");
        }
        if (!missing.isEmpty()) {
            throw exception0(PARAM_INVALID.getCode(), "缺少必填参数：{}", String.join("、", missing));
        }
        if (longitude < -180 || longitude > 180) {
            throw exception0(PARAM_INVALID.getCode(), "longitude 需在 -180 ~ 180 之间，当前值：{}", longitude);
        }
        if (latitude < -90 || latitude > 90) {
            throw exception0(PARAM_INVALID.getCode(), "latitude 需在 -90 ~ 90 之间，当前值：{}", latitude);
        }
        if (radius != null && radius <= 0) {
            throw exception0(PARAM_INVALID.getCode(), "radius 需大于 0，当前值：{}", radius);
        }
        // 半径入参与 /nearby/users 对齐：前端传的是 3000/10000 这类米值，换算成公里再查，
        // 否则 radius=3000 会被当成 3000 公里，等于不筛
        Double radiusKm = radius == null ? null : (radius > 100 ? radius / 1000.0 : radius);
        return success(matchService.nearby(SecurityFrameworkUtils.getLoginUserId(),
                cityCode, longitude, latitude, radiusKm));
    }

    @GetMapping
    @Operation(summary = "我的搭子（双向匹配列表，含剩余滑动次数）")
    @RequireAuthLevel(2)
    public CommonResult<MatchListVO> myMatches(@RequestParam(required = false) String cursor,
                                               @RequestParam(required = false, defaultValue = "20") Integer size) {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        List<MatchService.MatchItem> items = matchService.listMatches(userId, cursor, size);
        List<MatchVO> list = items.stream()
                .map(m -> new MatchVO(m.matchId(), m.peerUserId(), m.peerNickname(), m.peerAvatarUrl(),
                        m.peerAuthLevel(), m.peerSchoolId(), m.sessionId(), m.source(), m.matchedAt()))
                .toList();
        // 游标取最后一条的 matchId：雪花 ID 倒序，翻页不重不漏
        String nextCursor = list.size() < Math.max(size, 1) || list.isEmpty()
                ? null : String.valueOf(list.get(list.size() - 1).matchId());
        return success(new MatchListVO(list, nextCursor, nextCursor != null,
                matchService.remainSwipeQuota(userId)));
    }

    @PostMapping("/swipes")
    @Operation(summary = "滑动喜欢/跳过")
    @RequireAuthLevel(2)
    public CommonResult<SwipeRespVO> swipe(@Valid @RequestBody SwipeReqVO reqVO) {
        MateMatchDO match = matchService.swipe(SecurityFrameworkUtils.getLoginUserId(),
                reqVO.targetId(), reqVO.action());
        // sessionId 一起返回：前端加到搭子后要能直接跳进聊天，
        // 只给 matchId 的话它拿不到会话，只能提示"你们成为搭子了"却进不去。
        return success(new SwipeRespVO(match != null,
                match == null ? null : match.getMatchId(),
                match == null ? null : match.getSessionId()));
    }

    @DeleteMapping("/{peerId}")
    @Operation(summary = "解除搭子（删除好友，双向解除并归档单聊会话）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> removeMatch(@PathVariable("peerId") Long peerId) {
        matchService.removeMatch(SecurityFrameworkUtils.getLoginUserId(), peerId);
        return success(true);
    }
}
