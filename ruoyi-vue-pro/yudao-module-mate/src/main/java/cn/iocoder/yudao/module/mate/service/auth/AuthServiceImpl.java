package cn.iocoder.yudao.module.mate.service.auth;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.AuthRecordDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.AuthRecordMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.enums.AuthEnums;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.enums.audit.AuditStatusEnum;
import cn.iocoder.yudao.module.mate.framework.crypto.PhoneCryptoService;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.framework.idempotent.core.annotation.Idempotent;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2AccessTokenDO;
import cn.iocoder.yudao.module.system.service.oauth2.OAuth2TokenService;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.*;
import java.time.Duration;
import cn.iocoder.yudao.module.mate.service.user.CreditService;
import lombok.extern.slf4j.Slf4j;

/**
 * M1 用户与认证 Service 实现。
 * 外部核验均为替身：实名要素恒通过（格式校验），学籍转人工审核。业务状态机真实。
 */
@Slf4j
@Service
@Validated
public class AuthServiceImpl implements AuthService {

    private static final String SMS_KEY_PREFIX = "mate:sms:";
    private static final String EMAIL_KEY_PREFIX = "mate:email:";
    private static final String EMAIL_SEND_LOCK_PREFIX = "mate:email:send:";
    private static final String MOCK_SMS_CODE = "123456"; // 替身验证码
    /** 支付密码连续错误计数 / 冻结标记：达到 5 次冻结 1 小时 */
    private static final String PAY_FAIL_KEY_PREFIX = "mate:pay:pwd:fail:";
    private static final String PAY_FREEZE_KEY_PREFIX = "mate:pay:pwd:freeze:";
    private static final int PAY_FAIL_LIMIT = 5;
    private static final Duration PAY_FAIL_WINDOW = Duration.ofHours(1);
    private static final Duration PAY_FREEZE_DURATION = Duration.ofHours(1);
    private static final String QQ_EMAIL_PATTERN = "^[A-Za-z0-9._%+-]+@(qq\\.com|foxmail\\.com)$";
    private static final String OAUTH2_CLIENT_ID = "default";
    /**
     * 密码盐。登录密码与支付密码用不同前缀，保证同一串明文在两类密码下摘要不同，
     * 避免"登录密码泄露即等于支付密码"。
     */
    private static final String LOGIN_PWD_PEPPER = "mida-login-v1";
    private static final String PAY_PWD_PEPPER = "mida-pay-v1";
    /** 未认证用户的信用分基线：没有认证就没有分 */
    private static final int CREDIT_SCORE_UNVERIFIED = 0;
    /** 学生认证通过后的默认信用分 */
    private static final int CREDIT_SCORE_STUDENT = 600;
    private static final int MAX_AUTH_PAGE = 50;

    @Resource
    private SysUserMapper sysUserMapper;
    @Resource
    private AuthRecordMapper authRecordMapper;
    @Resource
    private PhoneCryptoService phoneCryptoService;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private MateMailService mateMailService;
    @Resource
    private OAuth2TokenService oauth2TokenService;
    @Resource
    private CreditService creditService;
    @Resource
    private AuditService auditService;

    @Override
    public void sendSmsCode(String phone) {
        // 替身：固定验证码，存 Redis 5 分钟。生产替换为短信服务商。
        stringRedisTemplate.opsForValue().set(SMS_KEY_PREFIX + phone, MOCK_SMS_CODE, 5, TimeUnit.MINUTES);
    }

    private void validateSmsCode(String phone, String code) {
        String cached = stringRedisTemplate.opsForValue().get(SMS_KEY_PREFIX + phone);
        if (cached == null || !cached.equals(code)) {
            throw exception(AUTH_SMS_CODE_INVALID);
        }
    }

    @Override
    @Idempotent(timeout = 10)
    @Transactional(rollbackFor = Exception.class)
    public Long register(String phone, String code, String nickname) {
        validateSmsCode(phone, code);
        String phoneHash = phoneCryptoService.hash(phone);
        if (sysUserMapper.selectByPhoneHash(phoneHash) != null) {
            throw exception(AUTH_PHONE_REGISTERED);
        }
        SysUserDO user = SysUserDO.builder()
                .nickname(StrUtil.blankToDefault(nickname, "搭子" + RandomUtil.randomString(6)))
                .phoneCipher(phoneCryptoService.encrypt(phone))
                .phoneHash(phoneHash)
                .gender(0).authLevel(AuthEnums.AuthLevel.L1.getLevel())
                .creditScore(CREDIT_SCORE_UNVERIFIED).status(0)
                .build();
        sysUserMapper.insert(user);
        return user.getUserId();
    }

    @Override
    public OAuth2AccessTokenDO login(String phone, String code) {
        validateSmsCode(phone, code);
        SysUserDO user = sysUserMapper.selectByPhoneHash(phoneCryptoService.hash(phone));
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        checkUserStatus(user);
        // 复用芋道 OAuth2 体系签发 C 端（MEMBER）令牌
        return issueToken(user);
    }

    @Override
    public OAuth2AccessTokenDO loginByPassword(String phone, String password) {
        if (StrUtil.isBlank(phone) || StrUtil.isBlank(password)) {
            // 与"密码错"同码，避免用返回码探测手机号是否存在
            throw exception(AUTH_PASSWORD_INVALID);
        }
        SysUserDO user = sysUserMapper.selectByPhoneHash(phoneCryptoService.hash(phone));
        if (user == null) {
            throw exception(AUTH_PASSWORD_INVALID);
        }
        if (StrUtil.isBlank(user.getPassword())) {
            throw exception(AUTH_PASSWORD_NOT_SET);
        }
        if (!hashLoginPassword(user.getUserId(), password).equals(user.getPassword())) {
            throw exception(AUTH_PASSWORD_INVALID);
        }
        checkUserStatus(user);
        return issueToken(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void setPassword(Long userId, String oldPassword, String newPassword) {
        SysUserDO user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        validateNewPassword(newPassword);
        // 已设过密码才校验旧密码：首次设置时用户刚用验证码登录，无需旧密码
        if (StrUtil.isNotBlank(user.getPassword())
                && !hashLoginPassword(userId, StrUtil.nullToEmpty(oldPassword)).equals(user.getPassword())) {
            throw exception(AUTH_PASSWORD_INVALID);
        }
        SysUserDO update = new SysUserDO();
        update.setUserId(userId);
        update.setPassword(hashLoginPassword(userId, newPassword));
        update.setPasswordUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(update);
    }

    @Override
    public boolean hasPassword(Long userId) {
        SysUserDO user = sysUserMapper.selectById(userId);
        return user != null && StrUtil.isNotBlank(user.getPassword());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void setPayPassword(Long userId, String oldPayPassword, String newPayPassword) {
        SysUserDO user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        if (newPayPassword == null || !newPayPassword.matches("\\d{6}")) {
            throw exception(PARAM_INVALID); // 支付密码固定 6 位数字
        }
        if (StrUtil.isNotBlank(user.getPayPassword())) {
            verifyPayPassword(userId, oldPayPassword);
            if (hashPayPassword(userId, oldPayPassword).equals(hashPayPassword(userId, newPayPassword))) {
                throw exception(PARAM_INVALID); // 新旧支付密码不能相同
            }
        }
        SysUserDO update = new SysUserDO();
        update.setUserId(userId);
        update.setPayPassword(hashPayPassword(userId, newPayPassword));
        update.setPayPasswordUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(update);
    }

    @Override
    public boolean hasPayPassword(Long userId) {
        SysUserDO user = sysUserMapper.selectById(userId);
        return user != null && StrUtil.isNotBlank(user.getPayPassword());
    }

    @Override
    public void verifyPayPassword(Long userId, String rawPayPassword) {
        // 冻结期内连密码正确也不放行，否则冻结形同虚设
        if (getPayFreezeSeconds(userId) > 0) {
            throw exception(PAY_PASSWORD_FROZEN);
        }
        SysUserDO user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        if (StrUtil.isBlank(user.getPayPassword())) {
            throw exception(PAY_PASSWORD_NOT_SET);
        }
        if (rawPayPassword == null || !hashPayPassword(userId, rawPayPassword).equals(user.getPayPassword())) {
            int fails = increasePayFail(userId);
            if (fails >= PAY_FAIL_LIMIT) {
                // 第 5 次错误立即冻结并要求重新计时，计数清零避免"解冻后一次就再冻"
                stringRedisTemplate.opsForValue().set(PAY_FREEZE_KEY_PREFIX + userId, "1", PAY_FREEZE_DURATION);
                stringRedisTemplate.delete(PAY_FAIL_KEY_PREFIX + userId);
                // 独立事务记账，随后抛异常回滚外层也不影响这条流水
                creditService.change(userId, -10, CreditService.BIZ_PAY_FROZEN,
                        "支付密码连续错误 5 次，账号支付功能被冻结 1 小时");
                throw exception(PAY_PASSWORD_FROZEN);
            }
            throw exception(PAY_PASSWORD_INVALID);
        }
        // 输对一次就清零，避免"前几天错过几次"把今天的正确密码也拖进冻结
        stringRedisTemplate.delete(PAY_FAIL_KEY_PREFIX + userId);
    }

    @Override
    public long getPayFreezeSeconds(Long userId) {
        if (userId == null) {
            return 0L;
        }
        try {
            Long seconds = stringRedisTemplate.getExpire(PAY_FREEZE_KEY_PREFIX + userId, TimeUnit.SECONDS);
            return seconds == null || seconds < 0 ? 0L : seconds;
        } catch (RuntimeException ex) {
            // Redis 抖动不能让支付密码校验直接 500，降级成未冻结由密码校验兜底
            log.warn("[getPayFreezeSeconds][userId({}) Redis 不可用，按未冻结处理]", userId, ex);
            return 0L;
        }
    }

    @Override
    public int getPayFailCount(Long userId) {
        if (userId == null) {
            return 0;
        }
        try {
            String value = stringRedisTemplate.opsForValue().get(PAY_FAIL_KEY_PREFIX + userId);
            if (StrUtil.isBlank(value)) {
                return 0;
            }
            return Integer.parseInt(value);
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    /** 首次失败时给计数 key 设窗口期，窗口内累计；返回累计次数 */
    private int increasePayFail(Long userId) {
        try {
            String key = PAY_FAIL_KEY_PREFIX + userId;
            Long fails = stringRedisTemplate.opsForValue().increment(key);
            if (fails != null && fails == 1L) {
                stringRedisTemplate.expire(key, PAY_FAIL_WINDOW);
            }
            return fails == null ? 1 : fails.intValue();
        } catch (RuntimeException ex) {
            // 计数不可用时按 1 次算：本次仍然判密码错误，只是冻结可能推迟
            log.warn("[increasePayFail][userId({}) 计数失败]", userId, ex);
            return 1;
        }
    }

    @Override
    public CursorPage<AuthRecordDO> listVerifications(Long userId, String cursor, int size) {
        int pageSize = size <= 0 ? 10 : Math.min(size, MAX_AUTH_PAGE);
        Long beforeId = null;
        if (StrUtil.isNotBlank(cursor)) {
            try {
                beforeId = Long.valueOf(cursor);
            } catch (NumberFormatException ex) {
                throw exception(PARAM_INVALID);
            }
        }
        var rows = authRecordMapper.selectByUserCursor(userId, beforeId, pageSize);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = hasMore ? String.valueOf(rows.get(rows.size() - 1).getRecordId()) : null;
        // 认证记录列表要显示驳回原因/审批时间：一次性把这页的审批单捞回来，避免逐条查
        var tasks = auditService.mapByBiz(AuditBizTypeEnum.AUTH.getType(),
                rows.stream().map(AuthRecordDO::getRecordId).toList());
        for (AuthRecordDO row : rows) {
            AuditTaskDO task = tasks.get(row.getRecordId());
            if (task != null) {
                row.setRejectReason(task.getRejectReason());
                row.setAuditTime(task.getAuditTime());
            }
        }
        return new CursorPage<>(rows, nextCursor, hasMore);
    }

    private void validateNewPassword(String newPassword) {
        // 6-20 位、不允许纯数字、不允许空白：纯数字留给支付密码，避免两类密码混用
        if (newPassword == null || newPassword.length() < 6 || newPassword.length() > 20
                || newPassword.matches("^\\d+$") || StrUtil.containsAny(newPassword, " ", "\t")) {
            throw exception(PARAM_INVALID);
        }
    }

    private String hashLoginPassword(Long userId, String raw) {
        return DigestUtil.sha256Hex(userId + ":" + raw + ":" + LOGIN_PWD_PEPPER);
    }

    private String hashPayPassword(Long userId, String raw) {
        return DigestUtil.sha256Hex(userId + ":" + StrUtil.nullToEmpty(raw) + ":" + PAY_PWD_PEPPER);
    }

    @Override
    public void sendEmailCode(String email) {
        String normalized = normalizeEmail(email);
        if (!normalized.matches(QQ_EMAIL_PATTERN)) {
            throw exception(PARAM_INVALID);
        }
        String emailHash = phoneCryptoService.hash(normalized);
        String lockKey = EMAIL_SEND_LOCK_PREFIX + emailHash;
        Boolean first = stringRedisTemplate.opsForValue()
                .setIfAbsent(lockKey, "1", 60, TimeUnit.SECONDS);
        if (Boolean.FALSE.equals(first)) {
            throw exception(QUOTA_EXCEEDED);
        }
        boolean sent = false;
        try {
            String code = RandomUtil.randomNumbers(6);
            mateMailService.sendLoginCode(normalized, code);
            stringRedisTemplate.opsForValue()
                    .set(EMAIL_KEY_PREFIX + emailHash, code, 5, TimeUnit.MINUTES);
            sent = true;
        } finally {
            if (!sent) {
                stringRedisTemplate.delete(lockKey);
            }
        }
    }

    @Override
    public OAuth2AccessTokenDO loginByEmail(String email, String code) {
        String normalized = normalizeEmail(email);
        if (!normalized.matches(QQ_EMAIL_PATTERN)) {
            throw exception(PARAM_INVALID);
        }
        assertEmailCode(normalized, code);
        SysUserDO user = sysUserMapper.selectByEmailHash(phoneCryptoService.hash(normalized));
        if (user == null) {
            throw exception(AUTH_EMAIL_NOT_BOUND);
        }
        checkUserStatus(user);
        clearEmailCode(normalized);
        return issueToken(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OAuth2AccessTokenDO bindEmailAndLogin(String email, String emailCode, String phone, String smsCode) {
        String normalized = normalizeEmail(email);
        if (!normalized.matches(QQ_EMAIL_PATTERN)) {
            throw exception(PARAM_INVALID);
        }
        assertEmailCode(normalized, emailCode);
        validateSmsCode(phone, smsCode);
        SysUserDO user = sysUserMapper.selectByPhoneHash(phoneCryptoService.hash(phone));
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        checkUserStatus(user);
        String emailHash = phoneCryptoService.hash(normalized);
        SysUserDO bound = sysUserMapper.selectByEmailHash(emailHash);
        if (bound != null && !bound.getUserId().equals(user.getUserId())) {
            throw exception(AUTH_EMAIL_ALREADY_BOUND);
        }
        if (StrUtil.isNotBlank(user.getEmailHash()) && !emailHash.equals(user.getEmailHash())) {
            throw exception(AUTH_EMAIL_ALREADY_BOUND);
        }
        SysUserDO update = new SysUserDO();
        update.setUserId(user.getUserId());
        update.setEmailCipher(phoneCryptoService.encrypt(normalized));
        update.setEmailHash(emailHash);
        sysUserMapper.updateById(update);
        clearEmailCode(normalized);
        return issueToken(user);
    }

    private String normalizeEmail(String email) {
        String normalized = StrUtil.trim(email);
        if (normalized == null) {
            throw exception(PARAM_INVALID);
        }
        return normalized.toLowerCase();
    }

    private void assertEmailCode(String email, String code) {
        String cached = stringRedisTemplate.opsForValue()
                .get(EMAIL_KEY_PREFIX + phoneCryptoService.hash(email));
        if (cached == null || !cached.equals(code)) {
            throw exception(AUTH_SMS_CODE_INVALID);
        }
    }

    private void clearEmailCode(String email) {
        stringRedisTemplate.delete(EMAIL_KEY_PREFIX + phoneCryptoService.hash(email));
    }

    private void checkUserStatus(SysUserDO user) {
        if (user.getStatus() != null && user.getStatus() == 2) {
            throw exception(RESOURCE_OWNER_MISMATCH); // 封禁
        }
    }

    private OAuth2AccessTokenDO issueToken(SysUserDO user) {
        return oauth2TokenService.createAccessToken(user.getUserId(),
                UserTypeEnum.MEMBER.getValue(), OAUTH2_CLIENT_ID, null);
    }

    @Override
    @Idempotent(timeout = 10)
    @Transactional(rollbackFor = Exception.class)
    public Long submitVerification(Long userId, Integer authType, String materialDigest,
                                   String reportNo, String realName, String idCard) {
        SysUserDO user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        AuthRecordDO record = AuthRecordDO.builder()
                .userId(userId).authType(authType).materialDigest(materialDigest)
                // 统一审批：提交即待审批，审批通过前不升级等级、不给权益
                .verifyChannel("MANUAL")
                .verifyResult(AuthEnums.VerifyResult.MANUAL.getResult())
                .build();
        if (authType == AuthEnums.AuthType.REAL_NAME.getType()) {
            // L2 实名：仅校验身份证格式；核验结论由人工审批给出
            if (StrUtil.isBlank(idCard) || !idCard.matches("^\\d{17}[\\dXx]$")) {
                throw exception(PARAM_INVALID);
            }
            record.setAuthLevel(AuthEnums.AuthLevel.L2.getLevel());
            record.setRealNameMask(maskRealName(realName));
            record.setIdCardMask(maskIdCard(idCard));

            // 同证件号重复提交视为幂等（已经通过的那条直接返回，不重复走审批）；
            // 换了证件号必须先审批：审批期间原认证继续有效，通过后才切换，避免随手一改就把实名换人。
            AuthRecordDO passed = authRecordMapper.selectLatestByResult(userId,
                    AuthEnums.AuthType.REAL_NAME.getType(), AuthEnums.VerifyResult.PASS.getResult());
            if (passed != null && StrUtil.equals(passed.getIdCardMask(), record.getIdCardMask())) {
                return passed.getRecordId();
            }
            AuthRecordDO latest = authRecordMapper.selectLatest(userId, AuthEnums.AuthType.REAL_NAME.getType());
            if (latest != null && latest.getVerifyResult() != null
                    && latest.getVerifyResult() == AuthEnums.VerifyResult.MANUAL.getResult()) {
                // 待审批不允许再提一份；已驳回(FAIL)则允许修改后重提
                throw exception(AUTH_IDENTITY_CHANGE_PENDING);
            }
        } else if (authType == AuthEnums.AuthType.SCHOOL.getType()) {
            // L3 学校：报告编号唯一绑定，转人工审批
            if (StrUtil.isBlank(reportNo)) {
                throw exception(PARAM_INVALID);
            }
            AuthRecordDO latest = authRecordMapper.selectLatest(userId, AuthEnums.AuthType.SCHOOL.getType());
            if (latest != null && latest.getVerifyResult() != null
                    && latest.getVerifyResult() == AuthEnums.VerifyResult.MANUAL.getResult()) {
                throw exception(AUTH_CERT_PENDING);
            }
            AuthRecordDO sameReport = authRecordMapper.selectByReportNo(reportNo);
            if (sameReport != null) {
                // report_no 全局唯一：只有"本人上一次被驳回"才允许复用并重提，
                // 别人占用的、或本人已经通过/在审的，都不允许再提交
                if (!StrUtil.equals(String.valueOf(sameReport.getUserId()), String.valueOf(userId))
                        || sameReport.getVerifyResult() == null
                        || sameReport.getVerifyResult() != AuthEnums.VerifyResult.FAIL.getResult()) {
                    throw exception(AUTH_REPORT_NO_BOUND);
                }
                authRecordMapper.resetForResubmit(sameReport.getRecordId(), materialDigest);
                if (auditService.getByBiz(AuditBizTypeEnum.AUTH.getType(), sameReport.getRecordId()) == null) {
                    // 统一审批上线前就存在的驳回记录没有审批单，这里补建一张待审批单
                    auditService.submit(AuditBizTypeEnum.AUTH.getType(), sameReport.getRecordId(), userId,
                            "学生认证", "报告号 " + reportNo);
                } else {
                    auditService.resubmitByBiz(AuditBizTypeEnum.AUTH.getType(), sameReport.getRecordId());
                    auditService.updateSummary(AuditBizTypeEnum.AUTH.getType(), sameReport.getRecordId(),
                            "学生认证", "报告号 " + reportNo);
                }
                return sameReport.getRecordId();
            }
            record.setAuthLevel(AuthEnums.AuthLevel.L3.getLevel());
            record.setReportNo(reportNo);
        } else {
            throw exception(PARAM_INVALID);
        }
        authRecordMapper.insert(record);
        auditService.submit(AuditBizTypeEnum.AUTH.getType(), record.getRecordId(), userId,
                authType == AuthEnums.AuthType.REAL_NAME.getType() ? "实名认证" : "学生认证",
                auditDetailOf(record));
        return record.getRecordId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reviewAuthRecord(Long recordId, Integer action, String reason, String operator,
                                 Long auditorId, Integer schoolId) {
        if (action == null || (action != 1 && action != 2)) {
            throw exception(PARAM_INVALID);
        }
        AuthRecordDO record = authRecordMapper.selectById(recordId);
        if (record == null) {
            throw exception(AUTH_RECORD_NOT_EXISTS);
        }
        if (record.getVerifyResult() == null
                || record.getVerifyResult() != AuthEnums.VerifyResult.MANUAL.getResult()) {
            throw exception(RESOURCE_STATUS_INVALID); // 非待审批不可审核
        }
        ensureAuditTask(record);
        // 先走统一审批：状态非法/驳回无原因都会在这里被拦下，业务表不会被改脏
        if (action == 1) {
            auditService.approveByBiz(AuditBizTypeEnum.AUTH.getType(), recordId, auditorId, operator);
        } else {
            auditService.rejectByBiz(AuditBizTypeEnum.AUTH.getType(), recordId, reason, auditorId, operator);
        }
        AuthRecordDO update = new AuthRecordDO();
        update.setRecordId(recordId);
        update.setOperator(operator);
        if (action == 1) {
            update.setVerifyResult(AuthEnums.VerifyResult.PASS.getResult());
            update.setExpireAt(LocalDateTime.now().plusDays(30));
            authRecordMapper.updateById(update);
            // 换了证件/学籍后审核通过：旧的同类型"已通过"记录作废，只留这一条生效记录
            authRecordMapper.deleteSupersededPassed(record.getUserId(), record.getAuthType(), recordId);
            SysUserDO user = sysUserMapper.selectById(record.getUserId());
            upgradeLevel(user, record.getAuthLevel(), schoolId);
        } else {
            update.setVerifyResult(AuthEnums.VerifyResult.FAIL.getResult());
            authRecordMapper.updateById(update);
        }
    }

    /**
     * 历史待审记录（统一审批上线前就存在的）没有审批单：审核时补建一张待审批单，
     * 否则 approveByBiz 会报"审批单不存在"，管理员对着老数据永远点不了通过。
     */
    private void ensureAuditTask(AuthRecordDO record) {
        if (auditService.getByBiz(AuditBizTypeEnum.AUTH.getType(), record.getRecordId()) != null) {
            return;
        }
        auditService.submit(AuditBizTypeEnum.AUTH.getType(), record.getRecordId(), record.getUserId(),
                record.getAuthType() != null && record.getAuthType() == AuthEnums.AuthType.SCHOOL.getType()
                        ? "学生认证" : "实名认证",
                auditDetailOf(record));
    }

    /** 审批台摘要只用脱敏要素，明文姓名/证件号不进审批单 */
    private String auditDetailOf(AuthRecordDO record) {
        StringBuilder sb = new StringBuilder();
        if (StrUtil.isNotBlank(record.getRealNameMask())) {
            sb.append(record.getRealNameMask());
        }
        if (StrUtil.isNotBlank(record.getIdCardMask())) {
            sb.append(sb.isEmpty() ? "" : " · ").append(record.getIdCardMask());
        }
        if (StrUtil.isNotBlank(record.getReportNo())) {
            sb.append(sb.isEmpty() ? "" : " · ").append("报告号 ").append(record.getReportNo());
        }
        if (StrUtil.isNotBlank(record.getMaterialDigest())) {
            sb.append(sb.isEmpty() ? "" : " · ").append("摘要 ")
                    .append(StrUtil.maxLength(record.getMaterialDigest(), 32));
        }
        return sb.toString();
    }

    /** 等级只升不降；实名通过(L2)即建立基础信用 600 分，学校认证(L3)不再重复加 */
    private void upgradeLevel(SysUserDO user, int targetLevel, Integer schoolId) {
        if (user.getAuthLevel() != null && user.getAuthLevel() >= targetLevel) {
            return;
        }
        SysUserDO update = new SysUserDO();
        update.setUserId(user.getUserId());
        update.setAuthLevel(targetLevel);
        if (schoolId != null) {
            update.setSchoolId(schoolId);
        }
        // 需求：实名通过后默认 600 分。只在当前仍是 0 分时初始化，
        // 避免以后补认证把用户已经涨/扣过的分数重置回 600。
        boolean initCredit = targetLevel >= AuthEnums.AuthLevel.L2.getLevel()
                && (user.getCreditScore() == null || user.getCreditScore() == 0);
        if (initCredit) {
            // 先记"起点"流水再改等级：change() 是 REQUIRES_NEW 独立事务，
            // 若放在 updateById 之后，内外两个事务会争抢同一行的行锁。
            // 顺带解决信用分页只有扣分记录、看不出 600 分来源的问题。
            creditService.change(user.getUserId(), CREDIT_SCORE_STUDENT, CreditService.BIZ_AUTH,
                    "实名认证通过，建立基础信用");
        }
        sysUserMapper.updateById(update);
    }

    @Override
    public SysUserDO getUser(Long userId) {
        return sysUserMapper.selectById(userId);
    }

    @Override
    public java.util.List<SysUserDO> getUsers(java.util.Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return java.util.List.of();
        }
        // 只留有效 ID，避免空值/重复把 IN 查询拖成全表扫
        java.util.Set<Long> distinct = userIds.stream()
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
        if (distinct.isEmpty()) {
            return java.util.List.of();
        }
        return sysUserMapper.selectBatchIds(distinct);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateProfile(Long userId, String nickname, String avatarUrl) {
        SysUserDO user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw exception(AUTH_USER_NOT_EXISTS);
        }
        SysUserDO update = new SysUserDO();
        update.setUserId(userId);
        update.setNickname(StrUtil.trim(nickname));
        update.setAvatarUrl(StrUtil.trim(avatarUrl));
        sysUserMapper.updateById(update);
    }

    @Override
    public Integer getAuthLevel(Long userId) {
        SysUserDO user = sysUserMapper.selectById(userId);
        return user == null ? null : user.getAuthLevel();
    }

    @Override
    public AuthRecordDO getAuthRecord(Long recordId) {
        return authRecordMapper.selectById(recordId);
    }

    @Override
    public IdentityStatus getIdentityStatus(Long userId) {
        AuthRecordDO passed = authRecordMapper.selectLatestByResult(userId,
                AuthEnums.AuthType.REAL_NAME.getType(), AuthEnums.VerifyResult.PASS.getResult());
        AuthRecordDO latest = authRecordMapper.selectLatest(userId, AuthEnums.AuthType.REAL_NAME.getType());
        boolean pending = latest != null && latest.getVerifyResult() != null
                && latest.getVerifyResult() == AuthEnums.VerifyResult.MANUAL.getResult();
        AuditTaskDO task = latest == null ? null
                : auditService.getByBiz(AuditBizTypeEnum.AUTH.getType(), latest.getRecordId());
        Integer latestResult = latest == null ? null : latest.getVerifyResult();
        Integer auditStatus = null;
        if (latestResult != null) {
            if (latestResult == AuthEnums.VerifyResult.PASS.getResult()) {
                auditStatus = AuditStatusEnum.APPROVED.getStatus();
            } else if (latestResult == AuthEnums.VerifyResult.FAIL.getResult()) {
                auditStatus = AuditStatusEnum.REJECTED.getStatus();
            } else {
                auditStatus = AuditStatusEnum.PENDING.getStatus();
            }
        }
        String rejectReason = AuditStatusEnum.REJECTED.getStatus().equals(auditStatus)
                ? task == null ? null : task.getRejectReason() : null;
        LocalDateTime auditTime = task == null ? null : task.getAuditTime();
        if (passed == null) {
            return new IdentityStatus(false, null, null, null, null, null,
                    pending, pending ? latest.getRecordId() : null,
                    auditStatus, rejectReason, auditTime);
        }
        return new IdentityStatus(true, passed.getRealNameMask(), passed.getIdCardMask(),
                passed.getRecordId(),
                passed.getUpdateTime() != null ? passed.getUpdateTime() : passed.getCreateTime(),
                passed.getExpireAt(), pending, pending ? latest.getRecordId() : null,
                auditStatus, rejectReason, auditTime);
    }

    /**
     * 姓名脱敏：保留首字，其余打码（张三 → 张*，欧阳娜娜 → 欧***）。
     * 与微信实名一致，能对上号但看不出全名。
     */
    private String maskRealName(String realName) {
        String name = StrUtil.trim(realName);
        if (StrUtil.isBlank(name)) {
            return null;
        }
        if (name.length() == 1) {
            return name;
        }
        return name.charAt(0) + "*".repeat(name.length() - 1);
    }

    /** 证件号脱敏：保留前 6 后 4（110123********1234），中间固定打码 */
    private String maskIdCard(String idCard) {
        String id = StrUtil.trim(idCard).toUpperCase();
        if (id.length() <= 10) {
            return id.charAt(0) + "*".repeat(Math.max(0, id.length() - 1));
        }
        return id.substring(0, 6) + "*".repeat(id.length() - 10) + id.substring(id.length() - 4);
    }
}
