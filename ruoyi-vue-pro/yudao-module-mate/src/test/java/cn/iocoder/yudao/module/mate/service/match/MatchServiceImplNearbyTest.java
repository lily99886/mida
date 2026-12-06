package cn.iocoder.yudao.module.mate.service.match;

import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateLikeMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateMatchMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoLocation;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoRadiusCommandArgs;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B-5：附近的人默认半径 3km 搜不到任何种子用户（彼此相距 8-10km），改为默认 10km、上限 50km。
 * <p>
 * 查询用 GEORADIUS（{@code radius()}）而不是 GEOSEARCH（{@code search()}）：
 * 两者语义等价，但本地联调用的 Redis 5.0 不支持 GEOSEARCH。
 */
@ExtendWith(MockitoExtension.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class MatchServiceImplNearbyTest {

    private static final Long USER_ID = 1007L;

    @Mock
    private MateLikeMapper likeMapper;
    @Mock
    private MateMatchMapper matchMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private GeoOperations<String, String> geoOperations;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private MatchServiceImpl matchService;

    /** 跑一次 nearby 并抓出真正传给 Redis GEO 的半径 */
    private double capturedRadiusKm(Double radiusKm) {
        when(stringRedisTemplate.opsForGeo()).thenReturn(geoOperations);
        when(geoOperations.radius(anyString(), any(Circle.class), any(GeoRadiusCommandArgs.class)))
                .thenReturn(null);

        matchService.nearby(USER_ID, "513401", 102.0, 28.0, radiusKm);

        ArgumentCaptor<Circle> captor = ArgumentCaptor.forClass(Circle.class);
        verify(geoOperations).radius(anyString(), captor.capture(), any(GeoRadiusCommandArgs.class));
        return captor.getValue().getRadius().getValue();
    }

    @Test
    void defaultRadiusIs10km() {
        assertEquals(10.0, capturedRadiusKm(null));
    }

    @Test
    void explicitRadiusIsKept() {
        assertEquals(3.0, capturedRadiusKm(3.0));
    }

    @Test
    void radiusIsCappedAt50km() {
        assertEquals(50.0, capturedRadiusKm(10000.0));
    }

    /**
     * 加完好友（match 已存在）刷新页面，这个人不能再出现在"附近的人"里；
     * 否则用户会以为没加上，反复点"加搭子"。
     */
    @Test
    void alreadyMatchedPeersAreExcluded() {
        Long matchedId = 2002L;
        Long normalId = 2003L;
        when(stringRedisTemplate.opsForGeo()).thenReturn(geoOperations);
        GeoResults<GeoLocation<String>> results = new GeoResults<>(List.of(
                new GeoResult<>(new GeoLocation<>(matchedId.toString(), new Point(102.001, 28.001)),
                        new Distance(1.0, Metrics.KILOMETERS)),
                new GeoResult<>(new GeoLocation<>(normalId.toString(), new Point(102.002, 28.002)),
                        new Distance(2.0, Metrics.KILOMETERS))));
        when(geoOperations.radius(anyString(), any(Circle.class), any(GeoRadiusCommandArgs.class)))
                .thenReturn(results);
        when(matchMapper.selectPeerIds(USER_ID)).thenReturn(List.of(matchedId));
        when(sysUserMapper.selectById(anyLong())).thenAnswer(invocation -> {
            SysUserDO user = new SysUserDO();
            user.setUserId(invocation.getArgument(0));
            user.setNickname("用户" + invocation.getArgument(0));
            return user;
        });

        List<MatchService.NearbyUser> list = matchService.nearby(USER_ID, "513401", 102.0, 28.0, 3.0);

        assertEquals(1, list.size());
        assertTrue(list.stream().noneMatch(n -> matchedId.equals(n.userId())));
        assertEquals(normalId, list.get(0).userId());
    }
}
