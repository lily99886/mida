package cn.iocoder.yudao.module.mate.controller.v1.im;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.framework.auth.RequireAuthLevel;
import cn.iocoder.yudao.module.mate.enums.im.ImSessionTypeEnum;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.framework.web.CursorResult;
import cn.iocoder.yudao.module.mate.service.im.ImSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.UNAUTHORIZED;

/**
 * M3 会话接口 #25 / #26。
 * 包路径 controller.v1 → 不匹配芋道 **.controller.app.** 规则，因此不加 /app-api，路径与接口文档一致。
 */
@Tag(name = "用户端 - IM 会话")
@RestController
@RequestMapping("/api/v1/sessions")
@Validated
public class AppImSessionController {

    @Resource
    private ImSessionService sessionService;

    public record SessionVO(Long sessionId, Integer type, Long demandId, Long matchId, Integer memberCount,
                            Long maxSequence, Integer status, LocalDateTime lastActiveTime, Long unreadCount,
                            Long peerUserId, String peerNickname, String peerAvatarUrl, Integer peerAuthLevel,
                            Long lastSenderId, String lastSenderNickname, String lastContent, Boolean stranger,
                            String name) {
    }

    public record MemberVO(Long userId, Integer role, Long lastReadSeq,
                           String nickname, String avatarUrl, Integer authLevel) {
    }

    public record SessionDetailVO(SessionVO session, List<MemberVO> members) {
    }

    @Schema(name = "ImSessionCreateReqVO")
    public record CreateReqVO(@NotNull Long targetId, Long demandId, Long matchId) {
    }

    @Schema(name = "ImSessionCreateRespVO")
    public record CreateRespVO(Long sessionId, Integer type) {
    }

    public record CreateGroupReqVO(@NotBlank @Size(min = 2, max = 20) String name,
                                   @NotEmpty List<Long> memberIds) {
    }

    public record AddMembersReqVO(@NotEmpty List<Long> userIds) {
    }

    public record RenameReqVO(@NotBlank @Size(min = 2, max = 20) String name) {
    }

    public record MemberChangeRespVO(Long sessionId, Integer memberCount, Integer added) {
    }

    @PostMapping
    @Operation(summary = "发起单聊（两人之间幂等复用）")
    @RequireAuthLevel(2)
    public CommonResult<CreateRespVO> createSession(@Valid @RequestBody CreateReqVO reqVO) {
        Long sessionId = sessionService.getOrCreateSingleSession(requireLogin(), reqVO.targetId());
        return success(new CreateRespVO(sessionId, ImSessionTypeEnum.SINGLE.getType()));
    }

    @GetMapping
    @Operation(summary = "会话列表（含未读数）")
    public CommonResult<CursorResult<SessionVO>> listSessions(
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false, defaultValue = "20") Integer size) {
        Long userId = requireLogin();
        CursorPage<ImSessionService.SessionItem> page = sessionService.listSessions(userId, cursor, size);
        List<SessionVO> list = page.list().stream().map(AppImSessionController::toVO).toList();
        return success(new CursorResult<>(list, page.nextCursor(), page.hasMore()));
    }

    @PostMapping("/groups")
    @Operation(summary = "创建群聊（建群者为群主）")
    @RequireAuthLevel(2)
    public CommonResult<CreateRespVO> createGroup(@Valid @RequestBody CreateGroupReqVO reqVO) {
        Long sessionId = sessionService.createCustomGroup(requireLogin(), reqVO.name(), reqVO.memberIds());
        return success(new CreateRespVO(sessionId, ImSessionTypeEnum.GROUP.getType()));
    }

    @PostMapping("/{id}/members")
    @Operation(summary = "拉人进群（任意成员可拉）")
    @RequireAuthLevel(2)
    public CommonResult<MemberChangeRespVO> addMembers(@PathVariable("id") Long id,
                                                       @Valid @RequestBody AddMembersReqVO reqVO) {
        int added = sessionService.addMembers(requireLogin(), id, reqVO.userIds());
        ImSessionService.SessionDetail detail = sessionService.getSessionDetail(requireLogin(), id);
        return success(new MemberChangeRespVO(id, detail.session().memberCount(), added));
    }

    @DeleteMapping("/{id}/members/{userId}")
    @Operation(summary = "踢人出群（仅群主）")
    @RequireAuthLevel(2)
    public CommonResult<MemberChangeRespVO> removeMember(@PathVariable("id") Long id,
                                                         @PathVariable("userId") Long userId) {
        sessionService.removeMember(requireLogin(), id, userId);
        ImSessionService.SessionDetail detail = sessionService.getSessionDetail(requireLogin(), id);
        return success(new MemberChangeRespVO(id, detail.session().memberCount(), null));
    }

    @PutMapping("/{id}")
    @Operation(summary = "修改群名（仅群主）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> renameGroup(@PathVariable("id") Long id,
                                             @Valid @RequestBody RenameReqVO reqVO) {
        sessionService.renameGroup(requireLogin(), id, reqVO.name());
        return success(true);
    }

    @PostMapping("/{id}/quit")
    @Operation(summary = "退出群聊（群主需先解散）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> quitGroup(@PathVariable("id") Long id) {
        sessionService.quitGroup(requireLogin(), id);
        return success(true);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "解散群聊（仅群主）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> dissolveGroup(@PathVariable("id") Long id) {
        sessionService.dissolveGroup(requireLogin(), id);
        return success(true);
    }

    @GetMapping("/{id}")
    @Operation(summary = "会话详情 + 成员")
    @RequireAuthLevel(2)
    public CommonResult<SessionDetailVO> getSession(@PathVariable("id") Long id) {
        ImSessionService.SessionDetail detail = sessionService.getSessionDetail(requireLogin(), id);
        List<MemberVO> members = detail.members().stream()
                .map(m -> new MemberVO(m.userId(), m.role(), m.lastReadSeq(),
                        m.nickname(), m.avatarUrl(), m.authLevel()))
                .toList();
        return success(new SessionDetailVO(toVO(detail.session()), members));
    }

    /** #25 的未登录错误码是 1002，等级切面会返回 1003，所以这里显式判登录 */
    private Long requireLogin() {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        if (userId == null) {
            throw exception(UNAUTHORIZED);
        }
        return userId;
    }

    private static SessionVO toVO(ImSessionService.SessionItem item) {
        return new SessionVO(item.sessionId(), item.type(), item.demandId(), item.matchId(),
                item.memberCount(), item.maxSequence(), item.status(), item.lastActiveTime(), item.unreadCount(),
                item.peerUserId(), item.peerNickname(), item.peerAvatarUrl(), item.peerAuthLevel(),
                item.lastSenderId(), item.lastSenderNickname(), item.lastContent(), item.stranger(),
                item.name());
    }
}
