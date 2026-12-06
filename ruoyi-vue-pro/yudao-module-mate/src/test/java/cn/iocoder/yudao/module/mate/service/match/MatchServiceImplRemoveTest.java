package cn.iocoder.yudao.module.mate.service.match;

import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateMatchDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateLikeMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateMatchMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.moment.UserFollowMapper;
import cn.iocoder.yudao.module.mate.service.im.ImSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 删除搭子的边界：删除必须"随时删得掉"，不能因为关系记录已不存在就跳过会话归档。
 *
 * <p>线上踩过的坑：转账会给两人自动建一条单聊（match_id 为空），
 * 用户删好友时如果 match 记录已被删过就直接 return，
 * 那条会话会一直挂在聊天列表里——"删了怎么还在"。</p>
 */
@ExtendWith(MockitoExtension.class)
class MatchServiceImplRemoveTest {

    private static final Long ME = 11L;
    private static final Long PEER = 22L;

    @Mock
    private MateLikeMapper likeMapper;
    @Mock
    private MateMatchMapper matchMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private UserFollowMapper userFollowMapper;
    @Mock
    private ImSessionService sessionService;

    @InjectMocks
    private MatchServiceImpl matchService;

    @Test
    void removeMatchStillArchivesSessionsWhenMatchRecordGone() {
        when(matchMapper.selectByLowHigh(ME, PEER)).thenReturn(null);

        matchService.removeMatch(ME, PEER);

        // match 已不存在：不删记录，但会话必须照样归档
        verify(matchMapper, never()).deletePhysicallyById(anyLong());
        verify(sessionService).archiveSinglesBetween(ME, PEER);
    }

    @Test
    void removeMatchDeletesRecordAndArchivesSessions() {
        MateMatchDO match = MateMatchDO.builder().matchId(99L).userLowId(ME).userHighId(PEER).build();
        when(matchMapper.selectByLowHigh(ME, PEER)).thenReturn(match);

        matchService.removeMatch(ME, PEER);

        verify(matchMapper).deletePhysicallyById(99L);
        verify(sessionService).archiveSinglesBetween(ME, PEER);
    }
}
