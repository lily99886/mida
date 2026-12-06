package cn.iocoder.yudao.module.mate.controller.admin.user;

import cn.hutool.core.util.NumberUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.AuthRecordDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskBlacklistDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.AuthRecordMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskBlacklistMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskEventMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.AUTH_USER_NOT_EXISTS;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/**
 * 管理后台 - 平台用户（C 端 sys_user）。
 *
 * <p>之前管理端"用户处置"没有用户列表接口，只能拿认证记录去重当线索，
 * 于是页面上挂了一句"后端暂无平台用户分页/状态接口"。这里把它补上：
 * 真实分页 + 封禁状态 + 最近认证，让"点查看"看到的是真数据，而不是推导出来的线索。
 *
 * <p>包路径在 {@code controller.admin.**}，框架会自动加 {@code /admin-api} 前缀，
 * 前端实际调用 {@code /admin-api/mate/user/**}。
 */
@Tag(name = "管理后台 - 平台用户")
@RestController
@RequestMapping("/mate/user")
@Validated
public class AdminUserController {

    @Resource
    private SysUserMapper sysUserMapper;
    @Resource
    private RiskBlacklistMapper blacklistMapper;
    @Resource
    private RiskEventMapper riskEventMapper;
    @Resource
    private AuthRecordMapper authRecordMapper;

    @Schema(name = "AdminUserPageItemVO")
    public record UserItemVO(Long userId, String nickname, String avatarUrl, Integer authLevel,
                             Integer creditScore, Integer gender, Integer schoolId, Integer status,
                             Boolean phoneBound, Boolean blocked, Integer blockType, String blockReason,
                             LocalDateTime registerTime, LocalDateTime lastAuthTime) {
    }

    @Schema(name = "AdminUserDetailVO")
    public record UserDetailVO(Long userId, String nickname, String avatarUrl, Integer authLevel,
                               Integer creditScore, Integer gender, Integer schoolId, Integer grade,
                               Integer status, Boolean phoneBound, Boolean emailBound,
                               LocalDateTime registerTime,
                               Boolean blocked, Integer blockType, String blockReason,
                               LocalDateTime blockedAt, String blockedBy,
                               String lastAuthType, Integer lastAuthLevel, LocalDateTime lastAuthTime,
                               Integer riskEventCount) {
    }

    @GetMapping("/page")
    @Operation(summary = "平台用户分页（支持用户 ID 精确 / 昵称模糊）")
    @PreAuthorize("@ss.hasPermission('mate:risk:query')")
    public CommonResult<PageResult<UserItemVO>> page(@Valid PageParam pageParam,
                                                     @RequestParam(value = "keyword", required = false) String keyword) {
        String kw = StrUtil.trim(keyword);
        Long asId = NumberUtil.isLong(kw) ? Long.valueOf(kw) : null;
        PageResult<SysUserDO> page = sysUserMapper.selectPage(pageParam,
                new LambdaQueryWrapperX<SysUserDO>()
                        .and(StrUtil.isNotBlank(kw), w -> {
                            w.like(SysUserDO::getNickname, kw);
                            if (asId != null) {
                                w.or().eq(SysUserDO::getUserId, asId);
                            }
                        })
                        .orderByDesc(SysUserDO::getUserId));

        List<SysUserDO> rows = page.getList();
        Map<Long, RiskBlacklistDO> blockMap = loadBlocks(rows.stream().map(SysUserDO::getUserId).toList());
        List<UserItemVO> list = rows.stream().map(user -> {
            RiskBlacklistDO block = blockMap.get(user.getUserId());
            AuthRecordDO auth = authRecordMapper.selectLatestByUser(user.getUserId());
            return new UserItemVO(user.getUserId(), user.getNickname(), user.getAvatarUrl(), user.getAuthLevel(),
                    user.getCreditScore(), user.getGender(), user.getSchoolId(), user.getStatus(),
                    StrUtil.isNotBlank(user.getPhoneHash()), block != null,
                    block == null ? null : block.getType(), block == null ? null : block.getReason(),
                    user.getCreateTime(), auth == null ? null : auth.getCreateTime());
        }).toList();
        return success(new PageResult<>(list, page.getTotal()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "平台用户详情（含封禁状态与最近认证）")
    @PreAuthorize("@ss.hasPermission('mate:risk:query')")
    public CommonResult<UserDetailVO> detail(@PathVariable("id") Long id) {
        SysUserDO user = sysUserMapper.selectById(id);
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        RiskBlacklistDO block = blacklistMapper.selectOne(new LambdaQueryWrapperX<RiskBlacklistDO>()
                .eq(RiskBlacklistDO::getUserId, id)
                .orderByDesc(RiskBlacklistDO::getId)
                .last("LIMIT 1"));
        AuthRecordDO auth = authRecordMapper.selectLatestByUser(id);
        int eventCount = riskEventMapper.selectListByUser(id).size();
        return success(new UserDetailVO(user.getUserId(), user.getNickname(), user.getAvatarUrl(),
                user.getAuthLevel(), user.getCreditScore(), user.getGender(), user.getSchoolId(), user.getGrade(),
                user.getStatus(), StrUtil.isNotBlank(user.getPhoneHash()), StrUtil.isNotBlank(user.getEmailHash()),
                user.getCreateTime(),
                block != null, block == null ? null : block.getType(), block == null ? null : block.getReason(),
                block == null ? null : block.getCreateTime(), block == null ? null : block.getCreator(),
                auth == null ? null : authTypeText(auth.getAuthType()),
                auth == null ? null : auth.getAuthLevel(),
                auth == null ? null : auth.getCreateTime(),
                eventCount));
    }

    /** 当前页批量取封禁状态，避免每行一次查询 */
    private Map<Long, RiskBlacklistDO> loadBlocks(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = userIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return blacklistMapper.selectList(new LambdaQueryWrapperX<RiskBlacklistDO>()
                        .in(RiskBlacklistDO::getUserId, ids)
                        .orderByDesc(RiskBlacklistDO::getId))
                .stream()
                .collect(Collectors.toMap(RiskBlacklistDO::getUserId, item -> item, (first, second) -> first));
    }

    private String authTypeText(Integer authType) {
        return Objects.equals(authType, 2) ? "学籍认证" : "实名认证";
    }
}
