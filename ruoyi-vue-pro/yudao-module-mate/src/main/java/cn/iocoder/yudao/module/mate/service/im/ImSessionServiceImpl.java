package cn.iocoder.yudao.module.mate.service.im;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.mate.dal.dataobject.im.ImSessionDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.im.ImSessionMemberDO;
import cn.iocoder.yudao.module.mate.dal.mysql.im.ImMessageMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.im.ImSessionMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.im.ImSessionMemberMapper;
import cn.iocoder.yudao.module.mate.enums.im.ImSessionTypeEnum;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.IM_GROUP_NAME_INVALID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.IM_NOT_GROUP;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.IM_SESSION_NOT_EXISTS;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PARAM_INVALID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.QUOTA_EXCEEDED;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.RESOURCE_OWNER_MISMATCH;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateMatchMapper;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateMatchDO;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import cn.iocoder.yudao.module.mate.dal.dataobject.im.ImMessageDO;

/**
 * M3 会话实现。
 * 会话列表用 (update_time, session_id) 组合游标，避免同一毫秒多条时漏数据；
 * 未读数按 im_message 精确统计（seq > last_read_seq 且非自己发送），不依赖 Redis 近似。
 */
@Service
@Validated
public class ImSessionServiceImpl implements ImSessionService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_GROUP_MEMBER = 200;
    private static final int MAX_GROUP_NAME_LENGTH = 20;
    private static final int MIN_GROUP_NAME_LENGTH = 2;
    private static final String CURSOR_SEPARATOR = "_";

    @Resource
    private ImSessionMapper sessionMapper;
    @Resource
    private ImSessionMemberMapper memberMapper;
    @Resource
    private ImMessageMapper messageMapper;
    @Resource
    private AuthService authService;
    @Resource
    private MateMatchMapper matchMapper;

    @Override
    public CursorPage<SessionItem> listSessions(Long userId, String cursor, int size) {
        int pageSize = normalizeSize(size);
        List<ImSessionMemberDO> memberships = memberMapper.selectListByUser(userId);
        if (memberships.isEmpty()) {
            return CursorPage.empty();
        }
        long[] cursorPair = parseCursor(cursor);
        List<SessionItem> items = new ArrayList<>();
        for (ImSessionMemberDO membership : memberships) {
            ImSessionDO session = sessionMapper.selectById(membership.getSessionId());
            if (session == null || Objects.equals(session.getStatus(), 2)) {
                continue;
            }
            // 游标过滤：严格小于 (updateTime, sessionId)，保证不重不漏
            long activeMillis = toMillis(session.getUpdateTime());
            if (cursorPair != null) {
                boolean afterCursor = activeMillis < cursorPair[0]
                        || (activeMillis == cursorPair[0] && session.getSessionId() < cursorPair[1]);
                if (!afterCursor) {
                    continue;
                }
            }
            items.add(toItem(session, membership));
        }
        items.sort(Comparator.comparing(SessionItem::lastActiveTime,
                        Comparator.nullsLast(Comparator.naturalOrder())).reversed()
                .thenComparing(SessionItem::sessionId, Comparator.reverseOrder()));
        boolean hasMore = items.size() > pageSize;
        List<SessionItem> page = hasMore ? new ArrayList<>(items.subList(0, pageSize)) : items;
        String nextCursor = hasMore ? buildCursor(page.get(page.size() - 1)) : null;
        return new CursorPage<>(page, nextCursor, hasMore);
    }

    @Override
    public SessionDetail getSessionDetail(Long userId, Long sessionId) {
        assertMember(userId, sessionId);
        ImSessionDO session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        // 已解散的群成员关系还在，但会话必须对所有成员不可见
        if (Objects.equals(session.getStatus(), 2)) {
            throw exception(IM_SESSION_NOT_EXISTS);
        }
        ImSessionMemberDO me = memberMapper.selectBySessionAndUser(sessionId, userId);
        List<ImSessionMemberDO> memberRows = memberMapper.selectListBySession(sessionId);
        // 一次批量取用户资料：群成员面板要显示昵称/头像，不能只有雪花号
        Map<Long, SysUserDO> userMap = authService
                .getUsers(memberRows.stream().map(ImSessionMemberDO::getUserId).toList())
                .stream()
                .collect(Collectors.toMap(SysUserDO::getUserId, user -> user, (a, b) -> a));
        List<MemberItem> members = memberRows.stream()
                .map(m -> {
                    SysUserDO user = userMap.get(m.getUserId());
                    return new MemberItem(m.getUserId(), m.getRole(), m.getLastReadSeq(),
                            user == null ? null : user.getNickname(),
                            user == null ? null : user.getAvatarUrl(),
                            user == null ? null : user.getAuthLevel());
                })
                .toList();
        return new SessionDetail(toItem(session, me), members);
    }

    @Override
    public Long createSingleSession(Long userLowId, Long userHighId, Long matchId) {
        ImSessionDO existing = sessionMapper.selectByMatchId(matchId);
        if (existing != null) {
            return existing.getSessionId();
        }
        // 复用两人已有的单聊（典型场景：先从闲置「聊一聊」聊过，之后才成为搭子）。
        // 不复用的话会为同一对人再建一条会话，消息被拆成两段、消息列表里同一个人出现两次。
        Long reused = findActiveSingleBetween(userLowId, userHighId);
        if (reused != null) {
            ImSessionDO bind = new ImSessionDO();
            bind.setSessionId(reused);
            bind.setMatchId(matchId);
            sessionMapper.updateById(bind);
            return reused;
        }
        ImSessionDO session = ImSessionDO.builder()
                .type(ImSessionTypeEnum.SINGLE.getType())
                .matchId(matchId)
                .memberCount(2)
                .maxSequence(0L)
                .status(0)
                .build();
        sessionMapper.insert(session);
        insertMember(session.getSessionId(), userLowId, 0);
        insertMember(session.getSessionId(), userHighId, 0);
        return session.getSessionId();
    }

    @Override
    public Long getOrCreateSingleSession(Long userId, Long targetUserId) {
        if (userId == null || targetUserId == null || Objects.equals(userId, targetUserId)) {
            throw exception(PARAM_INVALID);
        }
        // 先查"我参与的会话里，是否已存在与目标的两人单聊"，避免重复建会话把消息拆成两段
        Long existing = findActiveSingleBetween(userId, targetUserId);
        if (existing != null) {
            return existing;
        }
        ImSessionDO session = ImSessionDO.builder()
                .type(ImSessionTypeEnum.SINGLE.getType())
                .memberCount(2)
                .maxSequence(0L)
                .status(0)
                .build();
        sessionMapper.insert(session);
        insertMember(session.getSessionId(), userId, 0);
        insertMember(session.getSessionId(), targetUserId, 0);
        return session.getSessionId();
    }

    @Override
    public Long createGroupSession(Long demandId, Long ownerId, List<Long> memberIds) {
        ImSessionDO existing = sessionMapper.selectByDemandId(demandId);
        if (existing != null) {
            return existing.getSessionId();
        }
        List<Long> members = new ArrayList<>();
        members.add(ownerId);
        for (Long memberId : memberIds) {
            if (memberId != null && !members.contains(memberId)) {
                members.add(memberId);
            }
        }
        ImSessionDO session = ImSessionDO.builder()
                .type(ImSessionTypeEnum.GROUP.getType())
                .demandId(demandId)
                .memberCount(members.size())
                .maxSequence(0L)
                .status(0)
                .build();
        sessionMapper.insert(session);
        for (Long memberId : members) {
            insertMember(session.getSessionId(), memberId, memberId.equals(ownerId) ? 1 : 0);
        }
        return session.getSessionId();
    }

    @Override
    public Long createCustomGroup(Long ownerId, String name, List<Long> memberIds) {
        String groupName = normalizeGroupName(name);
        List<Long> members = new ArrayList<>();
        members.add(ownerId);
        if (memberIds != null) {
            for (Long memberId : memberIds) {
                if (memberId != null && !members.contains(memberId)) {
                    members.add(memberId);
                }
            }
        }
        if (members.size() < 2) {
            throw exception(PARAM_INVALID); // 只有自己一个人不算群
        }
        if (members.size() > MAX_GROUP_MEMBER) {
            throw exception(QUOTA_EXCEEDED);
        }
        ImSessionDO session = ImSessionDO.builder()
                .type(ImSessionTypeEnum.GROUP.getType())
                .name(groupName)
                .memberCount(members.size())
                .maxSequence(0L)
                .status(0)
                .build();
        sessionMapper.insert(session);
        for (Long memberId : members) {
            insertMember(session.getSessionId(), memberId, memberId.equals(ownerId) ? 1 : 0);
        }
        return session.getSessionId();
    }

    @Override
    public int addMembers(Long operatorId, Long sessionId, List<Long> userIds) {
        requireGroupSession(sessionId, IM_NOT_GROUP);
        assertMember(operatorId, sessionId);
        if (userIds == null || userIds.isEmpty()) {
            throw exception(PARAM_INVALID);
        }
        int added = 0;
        for (Long userId : userIds) {
            if (userId == null || memberMapper.existsMember(sessionId, userId)) {
                continue;
            }
            insertMember(sessionId, userId, 0);
            added++;
        }
        if (added > 0) {
            refreshMemberCount(sessionId);
        }
        return added;
    }

    @Override
    public void removeMember(Long operatorId, Long sessionId, Long targetUserId) {
        requireGroupSession(sessionId, IM_NOT_GROUP);
        requireGroupAdmin(sessionId, operatorId);
        if (Objects.equals(operatorId, targetUserId)) {
            throw exception(PARAM_INVALID); // 踢自己请用退群
        }
        if (!memberMapper.existsMember(sessionId, targetUserId)) {
            throw exception(PARAM_INVALID);
        }
        memberMapper.deleteBySessionAndUser(sessionId, targetUserId);
        refreshMemberCount(sessionId);
    }

    @Override
    public void renameGroup(Long operatorId, Long sessionId, String name) {
        requireGroupSession(sessionId, IM_NOT_GROUP);
        requireGroupAdmin(sessionId, operatorId);
        ImSessionDO update = new ImSessionDO();
        update.setSessionId(sessionId);
        update.setName(normalizeGroupName(name));
        sessionMapper.updateById(update);
    }

    @Override
    public void quitGroup(Long userId, Long sessionId) {
        requireGroupSession(sessionId, IM_NOT_GROUP);
        ImSessionMemberDO member = memberMapper.selectBySessionAndUser(sessionId, userId);
        if (member == null) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(member.getRole(), 1)) {
            throw exception(RESOURCE_OWNER_MISMATCH); // 群主需先解散，避免无人可管
        }
        memberMapper.deleteBySessionAndUser(sessionId, userId);
        refreshMemberCount(sessionId);
    }

    @Override
    public void dissolveGroup(Long operatorId, Long sessionId) {
        requireGroupSession(sessionId, IM_NOT_GROUP);
        requireGroupAdmin(sessionId, operatorId);
        ImSessionDO update = new ImSessionDO();
        update.setSessionId(sessionId);
        update.setStatus(2);
        sessionMapper.updateById(update);
    }

    @Override
    public void archiveSinglesBetween(Long userId, Long peerId) {
        if (userId == null || peerId == null) {
            return;
        }
        for (ImSessionMemberDO membership : memberMapper.selectListByUser(userId)) {
            ImSessionDO session = sessionMapper.selectById(membership.getSessionId());
            if (session == null || !Objects.equals(session.getStatus(), 0)) {
                continue;
            }
            if (!Objects.equals(session.getType(), ImSessionTypeEnum.SINGLE.getType())) {
                continue;
            }
            if (!memberMapper.existsMember(session.getSessionId(), peerId)) {
                continue;
            }
            ImSessionDO update = new ImSessionDO();
            update.setSessionId(session.getSessionId());
            update.setStatus(2);
            sessionMapper.updateById(update);
        }
    }

    /** 会话必须存在、未解散、且类型是群聊 */    private ImSessionDO requireGroupSession(Long sessionId, Object ignored) {
        ImSessionDO session = sessionId == null ? null : sessionMapper.selectById(sessionId);
        if (session == null || Objects.equals(session.getStatus(), 2)) {
            throw exception(IM_SESSION_NOT_EXISTS);
        }
        if (!Objects.equals(session.getType(), ImSessionTypeEnum.GROUP.getType())) {
            throw exception(IM_NOT_GROUP);
        }
        return session;
    }

    private void requireGroupAdmin(Long sessionId, Long userId) {
        ImSessionMemberDO member = memberMapper.selectBySessionAndUser(sessionId, userId);
        if (member == null || !Objects.equals(member.getRole(), 1)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
    }

    private void refreshMemberCount(Long sessionId) {
        int count = memberMapper.selectListBySession(sessionId).size();
        ImSessionDO update = new ImSessionDO();
        update.setSessionId(sessionId);
        update.setMemberCount(count);
        sessionMapper.updateById(update);
    }

    private String normalizeGroupName(String name) {
        String value = StrUtil.trim(name);
        if (StrUtil.isBlank(value) || value.length() < MIN_GROUP_NAME_LENGTH
                || value.length() > MAX_GROUP_NAME_LENGTH) {
            throw exception(IM_GROUP_NAME_INVALID);
        }
        return value;
    }

    @Override
    public void assertMember(Long userId, Long sessionId) {
        if (sessionId == null || !memberMapper.existsMember(sessionId, userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
    }

    @Override
    public List<Long> listMemberIds(Long sessionId) {
        return memberMapper.selectListBySession(sessionId).stream()
                .map(ImSessionMemberDO::getUserId)
                .toList();
    }

    @Override
    public void markRead(Long userId, Long sessionId, Long seq) {
        if (seq == null || seq <= 0) {
            return;
        }
        memberMapper.advanceLastReadSeq(sessionId, userId, seq);
    }

    /**
     * 两人之间"还活着"的单聊（status != 2）。已归档的会话不算，
     * 删好友后重新从闲置发起沟通时应当开一条新的，而不是把旧记录翻出来。
     */
    private Long findActiveSingleBetween(Long userId, Long targetUserId) {
        if (userId == null || targetUserId == null) {
            return null;
        }
        for (ImSessionMemberDO membership : memberMapper.selectListByUser(userId)) {
            ImSessionDO session = sessionMapper.selectById(membership.getSessionId());
            if (session == null || Objects.equals(session.getStatus(), 2)) {
                continue;
            }
            if (!Objects.equals(session.getType(), ImSessionTypeEnum.SINGLE.getType())) {
                continue;
            }
            if (memberMapper.existsMember(session.getSessionId(), targetUserId)) {
                return session.getSessionId();
            }
        }
        return null;
    }

    private void insertMember(Long sessionId, Long userId, Integer role) {
        memberMapper.insert(ImSessionMemberDO.builder()
                .sessionId(sessionId).userId(userId).role(role).lastReadSeq(0L).build());
    }

    private SessionItem toItem(ImSessionDO session, ImSessionMemberDO membership) {
        Long lastReadSeq = membership == null ? 0L : membership.getLastReadSeq();
        Long selfId = membership == null ? null : membership.getUserId();
        Long unread = membership == null ? 0L
                : messageMapper.countUnread(session.getSessionId(), lastReadSeq, selfId);

        // 单聊才有"对方"：互关=搭子，单向或都不关注=陌生人。群聊不做陌生人标记。
        Long peerUserId = null;
        if (Objects.equals(session.getType(), 1) && selfId != null) {
            for (ImSessionMemberDO member : memberMapper.selectListBySession(session.getSessionId())) {
                if (!Objects.equals(member.getUserId(), selfId)) {
                    peerUserId = member.getUserId();
                    break;
                }
            }
        }
        SysUserDO peer = safeUser(peerUserId);
        boolean stranger = isStranger(selfId, peerUserId);

        // 列表要显示"最后一条是谁说的"，取 seq 最大的一条即可
        ImMessageDO last = messageMapper.selectHistory(session.getSessionId(), null, 1).stream()
                .findFirst().orElse(null);
        Long lastSenderId = last == null ? null : last.getSenderId();
        String lastSenderNickname = null;
        if (lastSenderId != null && !Objects.equals(lastSenderId, selfId)) {
            SysUserDO lastSender = safeUser(lastSenderId);
            lastSenderNickname = lastSender == null ? null : lastSender.getNickname();
        }

        return new SessionItem(session.getSessionId(), session.getType(), session.getDemandId(),
                session.getMatchId(), session.getMemberCount(), session.getMaxSequence(), session.getStatus(),
                session.getUpdateTime(), unread,
                peerUserId, peer == null ? null : peer.getNickname(),
                peer == null ? null : peer.getAvatarUrl(), peer == null ? null : peer.getAuthLevel(),
                lastSenderId, lastSenderNickname, last == null ? null : last.getContent(), stranger,
                session.getName());
    }

    /**
     * 陌生人 = 两人之间没有搭子关系（mate_match 无行）。
     *
     * <p>这里必须和「我的搭子」列表（GET /matches）用同一个口径：好友关系只由 mate_match 表达，
     * 关注（user_follow）是 M5 动态流的独立概念，加搭子并不会写 user_follow。
     * 旧实现用「互相关注」判好友，导致刚刚加成功的搭子仍被标成陌生人，
     * 删好友（物理删 match）也不会让标记消失。删好友后 match 被物理删除，
     * 这里自然又变回陌生人，和「只能从闲置/需求发起沟通」的规则一致。
     */
    boolean isStranger(Long selfId, Long peerId) {
        if (selfId == null || peerId == null) {
            return false;
        }
        MateMatchDO match = matchMapper.selectByLowHigh(Math.min(selfId, peerId), Math.max(selfId, peerId));
        return match == null;
    }

    /** 用户注销或数据缺失时不能让整个会话列表挂掉 */
    private SysUserDO safeUser(Long userId) {
        if (userId == null) {
            return null;
        }
        try {
            return authService.getUser(userId);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private int normalizeSize(int size) {
        if (size <= 0) {
            return 20;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private long toMillis(LocalDateTime time) {
        return time == null ? 0L : time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private String buildCursor(SessionItem item) {
        return toMillis(item.lastActiveTime()) + CURSOR_SEPARATOR + item.sessionId();
    }

    /** 游标非法时按"从头开始"处理，不报 500 */
    private long[] parseCursor(String cursor) {
        if (StrUtil.isBlank(cursor)) {
            return null;
        }
        String[] parts = cursor.split(CURSOR_SEPARATOR);
        if (parts.length != 2) {
            return null;
        }
        try {
            return new long[]{Long.parseLong(parts[0]), Long.parseLong(parts[1])};
        } catch (NumberFormatException ex) {
            throw exception(PARAM_INVALID);
        }
    }
}
