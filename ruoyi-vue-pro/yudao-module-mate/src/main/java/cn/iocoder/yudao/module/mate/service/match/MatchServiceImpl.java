package cn.iocoder.yudao.module.mate.service.match;

import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateLikeDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateMatchDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateLikeMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateMatchMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.moment.UserFollowMapper;
import cn.iocoder.yudao.module.mate.event.MatchCreatedEvent;
import cn.iocoder.yudao.module.mate.service.im.ImSessionService;
import cn.hutool.core.util.StrUtil;
import jakarta.annotation.Resource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoLocation;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoRadiusCommandArgs;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.MATCH_QUOTA_EXCEEDED;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PARAM_INVALID;

@Service
@Validated
public class MatchServiceImpl implements MatchService {

    private static final int FREE_SWIPE_DAILY_LIMIT = 50;
    /** 前端未带城市时回落到本地默认城市（西昌），与 C 端首启默认一致 */
    private static final String DEFAULT_CITY_CODE = "513401";
    /**
     * userId → 最近一次上报的城市码。
     * GEO 是按城市分 key 存的（{@code geo:online:{cityCode}}），只拿到 userId 无法定位到哪个 key，
     * 名片算距离时必须先有这张对照表。
     */
    private static final String GEO_USER_CITY_KEY = "geo:user:city";

    @Resource
    private MateLikeMapper likeMapper;
    @Resource
    private MateMatchMapper matchMapper;
    @Resource
    private SysUserMapper sysUserMapper;
    @Resource
    private UserFollowMapper userFollowMapper;
    @Resource
    private ImSessionService sessionService;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ApplicationEventPublisher eventPublisher;

    private String geoKey(String cityCode) {
        return "geo:online:" + cityCode;
    }

    @Override
    public void reportLocation(Long userId, Double longitude, Double latitude, String cityCode) {
        stringRedisTemplate.opsForGeo().add(geoKey(cityCode), new Point(longitude, latitude), userId.toString());
        // 记下"这个人在哪个城市的 GEO 里"，否则名片算距离时不知道去哪个 key 找
        if (StrUtil.isNotBlank(cityCode)) {
            stringRedisTemplate.opsForHash().put(GEO_USER_CITY_KEY, userId.toString(), cityCode);
        }
    }

    @Override
    public List<NearbyUser> nearby(Long userId, String cityCode, Double longitude, Double latitude, Double radiusKm) {
        SysUserDO me = sysUserMapper.selectById(userId);
        // 默认 10km：种子用户彼此相距 8-10km，3km 会一个都搜不到；上限 50km 防止全表扫描
        double radius = radiusKm == null ? 10.0 : Math.min(radiusKm, 50.0);
        // 用 GEORADIUS 而不是 GEOSEARCH：两者语义等价，
        // 但 GEOSEARCH 要 Redis 6.2+，本地联调用的 5.0 会直接报 unknown command。
        Circle circle = new Circle(new Point(longitude, latitude), new Distance(radius, Metrics.KILOMETERS));
        GeoResults<GeoLocation<String>> results = stringRedisTemplate.opsForGeo()
                .radius(geoKey(cityCode), circle,
                        GeoRadiusCommandArgs.newGeoRadiusArgs().includeDistance().sortAscending().limit(50));
        List<NearbyUser> list = new ArrayList<>();
        if (results == null) {
            return list;
        }
        // 已经是搭子的人不再出现在"附近的人"里：加完好友刷新就消失，符合用户预期；
        // 删好友后 match 行被物理删除，会重新回到推荐位。
        Set<Long> matchedPeers = new HashSet<>(matchMapper.selectPeerIds(userId));
        for (var content : results.getContent()) {
            Long uid = Long.valueOf(content.getContent().getName());
            if (uid.equals(userId) || matchedPeers.contains(uid)) {
                continue;
            }
            SysUserDO u = sysUserMapper.selectById(uid);
            if (u == null) {
                continue;
            }
            double dist = content.getDistance().getValue();
            list.add(new NearbyUser(uid, u.getNickname(), u.getAuthLevel(), u.getSchoolId(), dist,
                    u.getAvatarUrl(), u.getGender()));
        }
        // 排序：同校优先(1.35) × (认证加权 + 距离衰减)
        Integer mySchool = me == null ? null : me.getSchoolId();
        list.sort(Comparator.comparingDouble((NearbyUser n) -> {
            double schoolCoef = (mySchool != null && mySchool.equals(n.schoolId())) ? 1.35 : 1.0;
            double authScore = (n.authLevel() == null ? 1 : n.authLevel()) / 3.0;
            double distDecay = 1.0 / (1.0 + n.distanceKm());
            return -(schoolCoef * (authScore + distDecay));
        }));
        return list;
    }

    @Override
    public List<NearbyUser> nearbySelf(Long userId, String cityCode, Double radiusKm, Integer gender) {
        String city = StrUtil.isBlank(cityCode) ? DEFAULT_CITY_CODE : cityCode;
        // 用"我上次上报的坐标"当圆心：前端不传经纬度，服务端也不能瞎猜
        List<Point> positions = stringRedisTemplate.opsForGeo().position(geoKey(city), userId.toString());
        Point self = positions == null || positions.isEmpty() ? null : positions.get(0);
        if (self == null) {
            return List.of();
        }
        List<NearbyUser> list = nearby(userId, city, self.getX(), self.getY(), radiusKm);
        if (gender == null) {
            return list;
        }
        return list.stream().filter(n -> Objects.equals(n.gender(), gender)).toList();
    }

    @Override
    public Double distanceKmBetween(Long me, Long target) {
        if (me == null || target == null || me.equals(target)) {
            // 自己到自己没有"距离"语义，返回未知，别让名片显示 0m
            return null;
        }
        String myCity = cityOf(me);
        if (!myCity.equals(cityOf(target))) {
            // 两人不在同一个城市 GEO key 里，跨 key 算不出真实距离：返回未知，不编一个
            return null;
        }
        Distance distance = stringRedisTemplate.opsForGeo()
                .distance(geoKey(myCity), me.toString(), target.toString(), Metrics.KILOMETERS);
        return distance == null ? null : distance.getValue();
    }

    /**
     * 取用户所在城市。老数据没写过对照表时按单城市部署的默认城市兜底；
     * 该用户若不在这个 GEO 里，GEODIST 返回 null，因此兜底不会造出假距离。
     */
    private String cityOf(Long userId) {
        Object city = stringRedisTemplate.opsForHash().get(GEO_USER_CITY_KEY, userId.toString());
        if (city == null || StrUtil.isBlank(city.toString())) {
            return DEFAULT_CITY_CODE;
        }
        return city.toString();
    }

    @Override
    public List<MatchItem> listMatches(Long userId, String cursor, int size) {
        int pageSize = size <= 0 ? 20 : Math.min(size, 50);
        Long beforeId = parseCursor(cursor);
        List<MateMatchDO> matches = matchMapper.selectByUser(userId, beforeId, pageSize);
        if (matches.isEmpty()) {
            return List.of();
        }
        return matches.stream().map(m -> {
            Long peerId = Objects.equals(m.getUserLowId(), userId) ? m.getUserHighId() : m.getUserLowId();
            SysUserDO peer = sysUserMapper.selectById(peerId);
            return new MatchItem(m.getMatchId(), peerId,
                    peer == null ? null : peer.getNickname(),
                    peer == null ? null : peer.getAvatarUrl(),
                    peer == null ? null : peer.getAuthLevel(),
                    peer == null ? null : peer.getSchoolId(),
                    m.getSessionId(), m.getSource(), m.getCreateTime());
        }).toList();
    }

    @Override
    public int remainSwipeQuota(Long userId) {
        String quotaKey = "swipe:quota:" + userId + ":" + LocalDate.now();
        String used = stringRedisTemplate.opsForValue().get(quotaKey);
        int usedCount = used == null ? 0 : Integer.parseInt(used);
        return Math.max(FREE_SWIPE_DAILY_LIMIT - usedCount, 0);
    }

    /** 游标非法一律按"从头开始"，不报 500 */
    private Long parseCursor(String cursor) {
        if (StrUtil.isBlank(cursor)) {
            return null;
        }
        try {
            return Long.parseLong(cursor.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @Override
    public MateMatchDO swipe(Long userId, Long targetId, Integer action) {
        if (userId.equals(targetId)) {
            throw exception(PARAM_INVALID);
        }
        // 每日滑动配额（免费用户）
        String quotaKey = "swipe:quota:" + userId + ":" + LocalDate.now();
        Long count = stringRedisTemplate.opsForValue().increment(quotaKey);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(quotaKey, 1, TimeUnit.DAYS);
        }
        if (count != null && count > FREE_SWIPE_DAILY_LIMIT) {
            throw exception(MATCH_QUOTA_EXCEEDED);
        }
        // 写入单向动作（唯一约束 liker+likee）
        MateLikeDO like = likeMapper.selectByLikerAndLikee(userId, targetId);
        if (like == null) {
            likeMapper.insert(MateLikeDO.builder().likerId(userId).likeeId(targetId).action(action).build());
        } else {
            MateLikeDO up = new MateLikeDO();
            up.setLikeId(like.getLikeId());
            up.setAction(action);
            likeMapper.updateById(up);
        }
        if (action != 1) {
            return null;
        }
        // 反查对方是否也喜欢自己 → 双向匹配
        MateLikeDO reverse = likeMapper.selectByLikerAndLikee(targetId, userId);
        if (reverse == null || reverse.getAction() != 1) {
            return null;
        }
        long low = Math.min(userId, targetId);
        long high = Math.max(userId, targetId);
        MateMatchDO existing = matchMapper.selectByLowHigh(low, high);
        if (existing != null) {
            return existing;
        }
        MateMatchDO match = MateMatchDO.builder()
                .userLowId(low).userHighId(high).source(1).greetingUsed(0)
                .build();
        matchMapper.insert(match);
        eventPublisher.publishEvent(new MatchCreatedEvent(low, high, 1));
        // 监听器是同步 @EventListener，事件发布时已建好会话并回填 match.session_id；
        // 但上面这个内存对象是插入时的快照，sessionId 还是 null，
        // 所以重查一次把会话 ID 带出去，前端拿到就能直接进聊天。
        MateMatchDO created = matchMapper.selectByLowHigh(low, high);
        return created != null ? created : match;
    }

    @Override
    public void ensureFollowMatch(Long userId, Long targetId) {
        if (userId == null || targetId == null || userId.equals(targetId)) {
            return;
        }
        long low = Math.min(userId, targetId);
        long high = Math.max(userId, targetId);
        if (matchMapper.selectByLowHigh(low, high) != null) {
            return;
        }
        try {
            // 不发 MatchCreatedEvent：关注只是"成为搭子"，不该顺手开一个空会话把消息列表刷满
            matchMapper.insert(MateMatchDO.builder()
                    .userLowId(low).userHighId(high).source(MATCH_SOURCE_FOLLOW).greetingUsed(0)
                    .build());
        } catch (DuplicateKeyException ignored) {
            // 并发下另一条已经写入，幂等成功
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeMatch(Long userId, Long peerId) {
        if (userId == null || peerId == null || userId.equals(peerId)) {
            throw exception(PARAM_INVALID);
        }
        // 先解关系，不要求"必须存在"：重复点击、双方同时删除都应当成功（微信重复删除无提示）
        for (Long[] pair : new Long[][]{{userId, peerId}, {peerId, userId}}) {
            userFollowMapper.deleteByFollowerAndFollowee(pair[0], pair[1]);
            likeMapper.deletePhysicallyByLikerAndLikee(pair[0], pair[1]);
        }
        long low = Math.min(userId, peerId);
        long high = Math.max(userId, peerId);
        MateMatchDO match = matchMapper.selectByLowHigh(low, high);
        if (match != null) {
            // 物理删除而不是逻辑删除：uk_low_high 占用会让重新喜欢时插不进去
            matchMapper.deletePhysicallyById(match.getMatchId());
        }
        // 归档两人之间的全部单聊：不看 match 记录在不在，一律清。
        // 否则会出现"已经删了好友，但聊天列表里还挂着一条会话"：
        // 重复删除（match 已空）、转账时自动建的两人单聊（match_id 为空）、对方先删。
        sessionService.archiveSinglesBetween(userId, peerId);
    }
}
