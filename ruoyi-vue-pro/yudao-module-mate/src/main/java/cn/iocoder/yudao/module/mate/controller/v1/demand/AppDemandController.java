package cn.iocoder.yudao.module.mate.controller.v1.demand;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateDemandDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateSignupDO;
import cn.iocoder.yudao.module.mate.framework.auth.RequireAuthLevel;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.framework.web.CursorResult;
import cn.iocoder.yudao.module.mate.service.match.DemandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * C 端搭子需求接口。统一 /api/v1/demands（RESTful + 游标分页）。
 */
@Tag(name = "用户端 - 搭子需求")
@RestController
@RequestMapping("/api/v1/demands")
@Validated
public class AppDemandController {

    @Resource
    private DemandService demandService;

    public record CreateDemandReqVO(@NotBlank String title, @NotBlank String activityType,
                                    @NotNull LocalDateTime startTime, LocalDateTime endTime,
                                    @NotBlank String locationName, BigDecimal longitude, BigDecimal latitude,
                                    @NotBlank String cityCode, @NotNull Integer needCount,
                                    Integer genderLimit, Integer authLimit, Integer feeMode,
                                    Integer joinMode, String description) {}

    /** 编辑只允许改"内容"，人数/状态/归属一律由服务端维护 */
    public record UpdateDemandReqVO(String title, String activityType, LocalDateTime startTime,
                                    LocalDateTime endTime, String locationName, BigDecimal longitude,
                                    BigDecimal latitude, String cityCode, Integer needCount,
                                    Integer genderLimit, Integer authLimit, Integer feeMode,
                                    Integer joinMode, String description) {}
    public record SignupReqVO(String message) {}
    @Schema(name = "AppDemandSignupReviewReqVO")
    public record ReviewReqVO(@NotNull Integer action) {}

    /** 拼单进度：前端"实时跟进"直接轮询这一个接口即可 */
    public record ProgressRespVO(Long demandId, Integer status, Integer needCount, Integer joinedCount,
                                 Integer lack, Integer percent, LocalDateTime startTime) {}

    /**
     * 详情带上"我的报名状态"：以前前端为了反查报名状态去拉报名列表，
     * 没报过名的人会拿到 1004，页面就莫名弹「无权访问该资源」。
     */
    public record DemandDetailVO(MateDemandDO demand, Integer signupStatus) {}

    @PostMapping
    @Operation(summary = "发布需求单")
    @RequireAuthLevel(2)
    public CommonResult<Long> create(@Valid @RequestBody CreateDemandReqVO reqVO) {
        MateDemandDO demand = MateDemandDO.builder()
                .title(reqVO.title()).activityType(reqVO.activityType())
                .startTime(reqVO.startTime()).endTime(reqVO.endTime())
                .locationName(reqVO.locationName()).longitude(reqVO.longitude()).latitude(reqVO.latitude())
                .cityCode(reqVO.cityCode()).needCount(reqVO.needCount())
                .genderLimit(reqVO.genderLimit() == null ? 0 : reqVO.genderLimit())
                .authLimit(reqVO.authLimit() == null ? 1 : reqVO.authLimit())
                .feeMode(reqVO.feeMode() == null ? 0 : reqVO.feeMode())
                .joinMode(reqVO.joinMode())
                .description(reqVO.description())
                .build();
        return success(demandService.createDemand(SecurityFrameworkUtils.getLoginUserId(), demand));
    }

    @PutMapping("/{id}")
    @Operation(summary = "编辑需求（仅发起者，审核中/招募中可改）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> update(@PathVariable("id") Long id,
                                        @RequestBody UpdateDemandReqVO reqVO) {
        MateDemandDO patch = MateDemandDO.builder()
                .title(reqVO.title()).activityType(reqVO.activityType())
                .startTime(reqVO.startTime()).endTime(reqVO.endTime())
                .locationName(reqVO.locationName()).longitude(reqVO.longitude()).latitude(reqVO.latitude())
                .cityCode(reqVO.cityCode()).needCount(reqVO.needCount())
                .genderLimit(reqVO.genderLimit()).authLimit(reqVO.authLimit()).feeMode(reqVO.feeMode())
                .joinMode(reqVO.joinMode())
                .description(reqVO.description())
                .build();
        demandService.updateDemand(SecurityFrameworkUtils.getLoginUserId(), id, patch);
        return success(true);
    }

    @PostMapping("/{id}/submission")
    @Operation(summary = "提交草稿审核（草稿 → 审核中，仅发起者）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> submit(@PathVariable("id") Long id) {
        demandService.submitForAudit(SecurityFrameworkUtils.getLoginUserId(), id);
        return success(true);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除需求（仅发起者，已成团/进行中不可删）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> delete(@PathVariable("id") Long id) {
        demandService.deleteDemand(SecurityFrameworkUtils.getLoginUserId(), id);
        return success(true);
    }

    @DeleteMapping("/{id}/participation")
    @Operation(summary = "退出需求（报名者退出，成团后退出一律回到招募中）")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> quit(@PathVariable("id") Long id) {
        demandService.quitDemand(SecurityFrameworkUtils.getLoginUserId(), id);
        return success(true);
    }

    @GetMapping
    @Operation(summary = "需求广场(游标分页，sort=latest/hot/soon)")
    public CommonResult<CursorResult<MateDemandDO>> page(@RequestParam(required = false) String cursor,
                                                         @RequestParam(defaultValue = "10") Integer size,
                                                         @RequestParam(required = false) String cityCode,
                                                         @RequestParam(required = false) String activityType,
                                                         @RequestParam(required = false) Integer status,
                                                         @RequestParam(required = false) String sort) {
        CursorPage<MateDemandDO> page = demandService.cursorPage(cursor, size, cityCode, activityType, status, sort);
        return success(CursorResult.of(page));
    }

    @GetMapping("/joinable")
    @Operation(summary = "可参与拼单列表（游标分页，先到先得）")
    public CommonResult<CursorResult<MateDemandDO>> joinable(@RequestParam(required = false) String cursor,
                                                             @RequestParam(defaultValue = "10") Integer size,
                                                             @RequestParam(required = false) String cityCode,
                                                             @RequestParam(required = false) String activityType) {
        CursorPage<MateDemandDO> page = demandService.cursorPageJoinable(cursor, size, cityCode, activityType,
                SecurityFrameworkUtils.getLoginUserId());
        return success(CursorResult.of(page));
    }

    @GetMapping("/{id}")
    @Operation(summary = "需求详情（含我的报名状态）")
    public CommonResult<DemandDetailVO> get(@PathVariable("id") Long id) {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        // 审核中/已驳回/已关闭的需求只对发起者可见，其他人按"不存在"处理，避免泄露待审内容
        MateDemandDO demand = demandService.getDemandForViewer(id, userId);
        return success(new DemandDetailVO(demand, demandService.mySignupStatus(id, userId)));
    }

    @PostMapping("/{id}/signups")
    @Operation(summary = "报名（审核制需求）")
    @RequireAuthLevel(2)
    public CommonResult<Long> signup(@PathVariable("id") Long id, @RequestBody(required = false) SignupReqVO reqVO) {
        String message = reqVO == null ? null : reqVO.message();
        return success(demandService.signup(SecurityFrameworkUtils.getLoginUserId(), id, message));
    }

    @GetMapping("/{id}/join-eligibility")
    @Operation(summary = "拼单参与资格预检（能否参与 + 原因 + 剩余名额）")
    public CommonResult<DemandService.JoinEligibility> joinEligibility(@PathVariable("id") Long id) {
        return success(demandService.checkJoin(id, SecurityFrameworkUtils.getLoginUserId()));
    }

    @PostMapping("/{id}/join")
    @Operation(summary = "直接参与拼单（先到先得，满员自动成团）")
    @RequireAuthLevel(2)
    public CommonResult<MateDemandDO> join(@PathVariable("id") Long id) {
        return success(demandService.joinDemand(SecurityFrameworkUtils.getLoginUserId(), id));
    }

    @GetMapping("/{id}/participants")
    @Operation(summary = "拼单参与者名单（公开）")
    public CommonResult<List<DemandService.Participant>> participants(@PathVariable("id") Long id) {
        return success(demandService.listParticipants(id));
    }

    @PatchMapping("/{id}/signups/{signupId}")
    @Operation(summary = "审核报名(触发成团)")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> review(@PathVariable("id") Long id, @PathVariable("signupId") Long signupId,
                                        @Valid @RequestBody ReviewReqVO reqVO) {
        demandService.reviewSignup(SecurityFrameworkUtils.getLoginUserId(), id, signupId, reqVO.action());
        return success(true);
    }

    @PostMapping("/{id}/formation")
    @Operation(summary = "手动成团")
    @RequireAuthLevel(2)
    public CommonResult<Boolean> formation(@PathVariable("id") Long id) {
        demandService.manualFormation(SecurityFrameworkUtils.getLoginUserId(), id);
        return success(true);
    }

    @GetMapping("/{id}/signups")
    @Operation(summary = "报名列表（发起者与已报名者可见，用于跟进拼单进度）")
    @RequireAuthLevel(2)
    public CommonResult<List<MateSignupDO>> signups(@PathVariable("id") Long id) {
        return success(demandService.listSignupsForOwner(SecurityFrameworkUtils.getLoginUserId(), id));
    }

    @GetMapping("/{id}/progress")
    @Operation(summary = "拼单进度（可轮询）")
    public CommonResult<ProgressRespVO> progress(@PathVariable("id") Long id) {
        MateDemandDO demand = demandService.getDemandForViewer(id, SecurityFrameworkUtils.getLoginUserId());
        int need = demand.getNeedCount() == null ? 0 : demand.getNeedCount();
        int joined = demand.getJoinedCount() == null ? 0 : demand.getJoinedCount();
        int lack = Math.max(need - joined, 0);
        int percent = need <= 0 ? 100 : Math.min(100, joined * 100 / need);
        return success(new ProgressRespVO(demand.getDemandId(), demand.getStatus(), need, joined,
                lack, percent, demand.getStartTime()));
    }
}
