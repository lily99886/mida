package cn.iocoder.yudao.module.mate.service.im;

import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateMatchDO;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateMatchMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 陌生人标记必须和「我的搭子」同一个口径：只认 mate_match。
 *
 * <p>历史 bug：旧实现用 user_follow 互相关注判好友，但加搭子（swipe 双向喜欢）
 * 只写 mate_match、不写 user_follow，于是刚加成功的搭子在消息列表里全被标成「陌生人」；
 * 反过来删好友物理删 match 也不会让标记消失。
 */
@ExtendWith(MockitoExtension.class)
class ImSessionServiceImplStrangerTest {

    private static final Long ME = 2129436821875662849L;
    private static final Long PEER = 2129460000000000102L;

    @Mock
    private MateMatchMapper matchMapper;

    @InjectMocks
    private ImSessionServiceImpl sessionService;

    @Test
    void matchExistsMeansFriendNotStranger() {
        when(matchMapper.selectByLowHigh(ME, PEER)).thenReturn(MateMatchDO.builder().build());

        assertFalse(sessionService.isStranger(ME, PEER));
    }

    @Test
    void matchDeletedMeansStrangerAgain() {
        // 删搭子是物理删除 match，删完立刻回到陌生人状态
        when(matchMapper.selectByLowHigh(ME, PEER)).thenReturn(null);

        assertTrue(sessionService.isStranger(ME, PEER));
    }

    @Test
    void missingPeerIsNotStranger() {
        // 群聊 / 数据缺失没有"对方"，不该打陌生人标记
        assertFalse(sessionService.isStranger(ME, null));
    }
}
