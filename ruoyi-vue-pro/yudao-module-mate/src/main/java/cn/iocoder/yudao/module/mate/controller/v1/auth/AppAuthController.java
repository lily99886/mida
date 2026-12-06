package cn.iocoder.yudao.module.mate.controller.v1.auth;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.AuthRecordDO;
import cn.iocoder.yudao.module.mate.framework.auth.RequireAuthLevel;
import cn.iocoder.yudao.module.mate.framework.web.CursorResult;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2AccessTokenDO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * C 端用户认证接口。统一 /api/v1 前缀（controller.v1 包，无芋道自动前缀）。
 */
@Tag(name = "用户端 - 认证")
@RestController
@RequestMapping("/api/v1/auth")
@Validated
public class AppAuthController {

    @Resource
    private AuthService authService;

    public record SmsReqVO(@NotBlank String phone) {}
    public record EmailReqVO(@NotBlank String email) {}
    public record EmailLoginReqVO(@NotBlank String email, @NotBlank String code) {}
    public record EmailBindReqVO(@NotBlank String email, @NotBlank String emailCode,
                                 @NotBlank String phone, @NotBlank String smsCode) {}
    public record RegisterReqVO(@NotBlank String phone, @NotBlank String code, String nickname) {}
    public record LoginReqVO(@NotBlank String phone, @NotBlank String code) {}
    public record VerificationReqVO(@NotNull Integer authType, String materialDigest,
                                    String reportNo, String realName, String idCard) {}
    public record TokenRespVO(@Schema(description = "用户 ID：生产为雪花号（15-19 位），测试/种子数据为 4 位短 ID；纯数字，前端不要写死长度") Long userId, String accessToken, String refreshToken, java.time.LocalDateTime expiresTime) {}
    public record ProfileRespVO(@Schema(description = "用户 ID：生产为雪花号（15-19 位），测试/种子数据为 4 位短 ID；纯数字，前端不要写死长度") Long userId, String nickname, Integer authLevel, Integer schoolId,
                                Integer creditScore, Integer gender, String avatarUrl) {}
    @Schema(name = "AuthUpdateProfileReqVO")
    public record UpdateProfileReqVO(@NotBlank @Size(max = 32) String nickname,
                                     @Size(max = 255) String avatarUrl,
                                     @Size(max = 100) String signature) {}

    @PostMapping("/sms-codes")
    @Operation(summary = "发送验证码")
    @PermitAll
    public CommonResult<Boolean> sendSmsCode(@Valid @RequestBody SmsReqVO reqVO) {
        authService.sendSmsCode(reqVO.phone());
        return success(true);
    }

    @PostMapping("/registrations")
    @Operation(summary = "手机号注册(L1)")
    @PermitAll
    public CommonResult<Long> register(@Valid @RequestBody RegisterReqVO reqVO) {
        return success(authService.register(reqVO.phone(), reqVO.code(), reqVO.nickname()));
    }

    @PostMapping("/sessions")
    @Operation(summary = "登录签发令牌")
    @PermitAll
    public CommonResult<TokenRespVO> login(@Valid @RequestBody LoginReqVO reqVO) {
        OAuth2AccessTokenDO token = authService.login(reqVO.phone(), reqVO.code());
        return success(toTokenResp(token));
    }

    @PostMapping("/email-codes")
    @Operation(summary = "发送QQ邮箱验证码")
    @PermitAll
    public CommonResult<Boolean> sendEmailCode(@Valid @RequestBody EmailReqVO reqVO) {
        authService.sendEmailCode(reqVO.email());
        return success(true);
    }

    @PostMapping("/email-sessions")
    @Operation(summary = "QQ邮箱登录")
    @PermitAll
    public CommonResult<TokenRespVO> loginByEmail(@Valid @RequestBody EmailLoginReqVO reqVO) {
        OAuth2AccessTokenDO token = authService.loginByEmail(reqVO.email(), reqVO.code());
        return success(toTokenResp(token));
    }

    @PostMapping("/email-bind-sessions")
    @Operation(summary = "QQ邮箱首次登录，绑定手机号账号")
    @PermitAll
    public CommonResult<TokenRespVO> bindEmailAndLogin(@Valid @RequestBody EmailBindReqVO reqVO) {
        OAuth2AccessTokenDO token = authService.bindEmailAndLogin(
                reqVO.email(), reqVO.emailCode(), reqVO.phone(), reqVO.smsCode());
        return success(toTokenResp(token));
    }

    private TokenRespVO toTokenResp(OAuth2AccessTokenDO token) {
        return new TokenRespVO(token.getUserId(), token.getAccessToken(),
                token.getRefreshToken(), token.getExpiresTime());
    }

    @PostMapping("/verifications")
    @Operation(summary = "提交实名(L2)/学校(L3)认证")
    @RequireAuthLevel(1)
    public CommonResult<Long> submitVerification(@Valid @RequestBody VerificationReqVO reqVO) {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        return success(authService.submitVerification(userId, reqVO.authType(), reqVO.materialDigest(),
                reqVO.reportNo(), reqVO.realName(), reqVO.idCard()));
    }

    @GetMapping("/verifications/{recordId}")
    @Operation(summary = "认证进度查询")
    @RequireAuthLevel(1)
    public CommonResult<AuthRecordDO> verificationProgress(@PathVariable("recordId") Long recordId) {
        return success(authService.getAuthRecord(recordId));
    }

    @GetMapping("/verifications")
    @Operation(summary = "我的认证记录（历史一直保留，游标分页）")
    @RequireAuthLevel(1)
    public CommonResult<CursorResult<AuthRecordDO>> verifications(@RequestParam(required = false) String cursor,
                                                                  @RequestParam(required = false, defaultValue = "10") Integer size) {
        return success(CursorResult.of(
                authService.listVerifications(SecurityFrameworkUtils.getLoginUserId(), cursor, size)));
    }

    /**
     * 已实名时前端要用它渲染"姓名 张* / 证件号 110123********1234"这类只读信息；
     * 提交认证后表单不能直接改，改要走 pendingChange 的变更审核流程。
     */
    public record IdentityRespVO(Boolean verified, String realNameMask, String idCardMask, Long recordId,
                                 java.time.LocalDateTime verifiedAt, java.time.LocalDateTime expireAt,
                                 Boolean pendingChange, Long pendingRecordId,
                                 Integer auditStatus, String rejectReason, java.time.LocalDateTime auditTime) {}

    @GetMapping("/identity")
    @Operation(summary = "我的实名状态")
    @RequireAuthLevel(1)
    public CommonResult<IdentityRespVO> identity() {
        AuthService.IdentityStatus status =
                authService.getIdentityStatus(SecurityFrameworkUtils.getLoginUserId());
        return success(new IdentityRespVO(status.verified(), status.realNameMask(), status.idCardMask(),
                status.recordId(), status.verifiedAt(), status.expireAt(),
                status.pendingChange(), status.pendingRecordId(),
                status.auditStatus(), status.rejectReason(), status.auditTime()));
    }

    // ==================== 密码登录 / 支付密码 ====================

    public record PasswordLoginReqVO(@NotBlank String phone, @NotBlank String password) {}
    public record SetPasswordReqVO(String oldPassword, @NotBlank String newPassword) {}
    public record SetPayPasswordReqVO(String oldPayPassword, @NotBlank String newPayPassword) {}
    /**
     * set=是否已设置；支付密码额外返回冻结信息，前端据此直接提示"已冻结，剩余 XX 分钟"
     * 而不是等用户输完密码才报错。
     */
    public record PasswordStateRespVO(Boolean set, Boolean frozen, Long freezeSeconds,
                                      Integer failCount, Integer remainAttempts) {}

    @PostMapping("/password-sessions")
    @Operation(summary = "手机号 + 密码登录（注册仍走短信验证码）")
    @PermitAll
    public CommonResult<TokenRespVO> loginByPassword(@Valid @RequestBody PasswordLoginReqVO reqVO) {
        return success(toTokenResp(authService.loginByPassword(reqVO.phone(), reqVO.password())));
    }

    @PutMapping("/password")
    @Operation(summary = "设置/修改登录密码")
    @RequireAuthLevel(1)
    public CommonResult<Boolean> setPassword(@Valid @RequestBody SetPasswordReqVO reqVO) {
        authService.setPassword(SecurityFrameworkUtils.getLoginUserId(),
                reqVO.oldPassword(), reqVO.newPassword());
        return success(true);
    }

    @GetMapping("/password")
    @Operation(summary = "是否已设置登录密码")
    @RequireAuthLevel(1)
    public CommonResult<PasswordStateRespVO> passwordState() {
        return success(new PasswordStateRespVO(
                authService.hasPassword(SecurityFrameworkUtils.getLoginUserId()),
                false, 0L, 0, 5));
    }

    @GetMapping("/pay-password")
    @Operation(summary = "是否已设置支付密码")
    @RequireAuthLevel(1)
    public CommonResult<PasswordStateRespVO> payPasswordState() {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        long freezeSeconds = authService.getPayFreezeSeconds(userId);
        int failCount = authService.getPayFailCount(userId);
        return success(new PasswordStateRespVO(authService.hasPayPassword(userId),
                freezeSeconds > 0, freezeSeconds, failCount, Math.max(0, 5 - failCount)));
    }

    @PostMapping("/pay-password")
    @Operation(summary = "设置/修改支付密码（6 位数字）")
    @RequireAuthLevel(1)
    public CommonResult<Boolean> setPayPassword(@Valid @RequestBody SetPayPasswordReqVO reqVO) {
        authService.setPayPassword(SecurityFrameworkUtils.getLoginUserId(),
                reqVO.oldPayPassword(), reqVO.newPayPassword());
        return success(true);
    }

    @GetMapping("/profile")
    @Operation(summary = "本人资料与等级")
    @RequireAuthLevel(1)
    public CommonResult<ProfileRespVO> profile() {
        SysUserDO user = authService.getUser(SecurityFrameworkUtils.getLoginUserId());
        return success(new ProfileRespVO(user.getUserId(), user.getNickname(), user.getAuthLevel(),
                user.getSchoolId(), user.getCreditScore(), user.getGender(), user.getAvatarUrl()));
    }

    @PutMapping("/profile")
    @Operation(summary = "更新本人资料")
    @RequireAuthLevel(1)
    public CommonResult<Boolean> updateProfile(@Valid @RequestBody UpdateProfileReqVO reqVO) {
        authService.updateProfile(SecurityFrameworkUtils.getLoginUserId(), reqVO.nickname(), reqVO.avatarUrl());
        return success(true);
    }
}
