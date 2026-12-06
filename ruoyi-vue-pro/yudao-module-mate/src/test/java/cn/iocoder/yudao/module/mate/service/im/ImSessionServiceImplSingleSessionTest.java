package cn.iocoder.yudao.module.mate.service.im;

import cn.iocoder.yudao.module.mate.dal.dataobject.im.ImSessionDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.im.ImSessionMemberDO;
import cn.iocoder.yudao.module.mate.dal.mysql.im.ImSessionMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.im.ImSessionMemberMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 加搭子建会话必须复用两人已有的单聊。
 *
 * <p>典型场景：买家先从闲置详情「聊一聊」和卖家聊过（此时没有 match），
 * 之后互相加搭子触发 MatchCreatedEvent。旧实现只按 matchId 查会话，
 * 查不到就新建 → 同一对人出现两条会话、消息被拆成两段。
 * 反过来，删好友会把会话归档（status=2），此时不能再复用旧记录，
 * 否则"删了好友还留着聊天入口"。两条边界都在这里锁住。
 */
@ExtendWith(MockitoExtension.class)
class ImSessionServiceImplSingleSessionTest {

    private static final Long ME = 2129436821875662849L;
    private static final Long PEER = 2129460000000000105L;
    private static final Long MATCH = 2129468994133528578L;
    private static final Long SECONDHAND_SESSION = 2129468941927026689L;

    @Mock
    private ImSessionMapper sessionMapper;
    @Mock
    private ImSessionMemberMapper memberMapper;

    @InjectMocks
    private ImSessionServiceImpl sessionService;

    private ImSessionDO session(Long id, Integer status) {
        ImSessionDO session = new ImSessionDO();
        session.setSessionId(id);
        session.setType(1);
        session.setStatus(status);
        session.setMemberCount(2);
        return session;
    }

    private ImSessionMemberDO membership(Long sessionId) {
        ImSessionMemberDO member = new ImSessionMemberDO();
        member.setSessionId(sessionId);
        member.setUserId(ME);
        return member;
    }

    @Test
    void matchReusesExistingSecondhandSession() {
        when(sessionMapper.selectByMatchId(MATCH)).thenReturn(null);
        when(memberMapper.selectListByUser(ME)).thenReturn(List.of(membership(SECONDHAND_SESSION)));
        when(sessionMapper.selectById(SECONDHAND_SESSION)).thenReturn(session(SECONDHAND_SESSION, 0));
        when(memberMapper.existsMember(SECONDHAND_SESSION, PEER)).thenReturn(true);

        Long sessionId = sessionService.createSingleSession(ME, PEER, MATCH);

        assertEquals(SECONDHAND_SESSION, sessionId);
        // 复用时要顺手把 matchId 绑到这条会话上，后面按 matchId 也能查到
        verify(sessionMapper).updateById(any(ImSessionDO.class));
        verify(sessionMapper, never()).insert(any(ImSessionDO.class));
    }

    @Test
    void archivedSessionIsNotReusedAfterDeletingFriend() {
        when(sessionMapper.selectByMatchId(MATCH)).thenReturn(null);
        when(memberMapper.selectListByUser(ME)).thenReturn(List.of(membership(SECONDHAND_SESSION)));
        // 删好友后会话被归档，不能再被翻出来
        when(sessionMapper.selectById(SECONDHAND_SESSION)).thenReturn(session(SECONDHAND_SESSION, 2));

        sessionService.createSingleSession(ME, PEER, MATCH);

        verify(sessionMapper).insert(any(ImSessionDO.class));
    }
}
