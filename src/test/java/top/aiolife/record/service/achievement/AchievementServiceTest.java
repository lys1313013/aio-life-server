package top.aiolife.record.service.achievement;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.api.AchievementController;
import top.aiolife.record.mapper.DeviceAchievementMapper;
import top.aiolife.record.mapper.UserAchievementMapper;
import top.aiolife.record.mapper.WardrobeAchievementMapper;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.AchievementSeenReq;
import top.aiolife.record.pojo.req.AchievementWearReq;
import top.aiolife.record.pojo.vo.AchievementItemVO;
import top.aiolife.record.pojo.vo.AchievementOverviewVO;
import top.aiolife.record.service.HomeSectionAccessGuard;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.support.AttachmentDatabaseFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 真实隔离 PostgreSQL 从控制器到回算和已读，Redis 锁和第三方请求使用测试替身。 */
class AchievementServiceTest extends AttachmentDatabaseFixture {
    private final HomeSectionAccessGuard menus = mock(HomeSectionAccessGuard.class);
    private final SecondaryLockGuard locks = mock(SecondaryLockGuard.class);
    private final AchievementAccount accounts = mock(AchievementAccount.class);
    private final AchievementAccess access = new AchievementAccess(menus, locks, accounts);
    private final AchievementSource local = mock(AchievementSource.class);
    private final DeviceAchievementMapper devices = mock(DeviceAchievementMapper.class);
    private final WardrobeAchievementMapper wardrobe = mock(WardrobeAchievementMapper.class);
    private final ExternalAchievementSource github = mock(ExternalAchievementSource.class);
    private final LocalDate past = LocalDate.of(2021, 1, 1);
    private final HashSet<String> visible = new HashSet<>();
    private UserAchievementMapper awards;
    private AchievementRefresh refresh;
    private AchievementController controller;

    @BeforeEach
    void prepare() throws Exception {
        jdbc.execute("TRUNCATE user_achievement");
        jdbc.update(
                "INSERT INTO sys_user(id,username,nickname,is_deleted) VALUES (51,'user51','甲',0),(52,'user52','乙',0)");
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(UserAchievementMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setConfiguration(config);
        factory.setDataSource(manager.getDataSource());
        awards = new SqlSessionTemplate(factory.getObject()).getMapper(UserAchievementMapper.class);
        visible.add("/profile/achievement");
        AchievementCatalog.all().forEach(badge -> visible.addAll(badge.menuPaths()));
        when(menus.accessibleMenus(anyLong())).thenReturn(visible);
        when(github.platform()).thenReturn("github");
        when(local.evaluate(eq(51L), any()))
                .thenReturn(Map.of(
                        "01", new AchievementProgress(3, past),
                        "02", new AchievementProgress(3, null),
                        "63", new AchievementProgress(1, past)));
        refresh = new AchievementRefresh(
                List.of(local, new WardrobeAchievementSource(wardrobe), new DeviceAchievementSource(devices), github),
                accounts,
                awards,
                redis());
        controller = new AchievementController(new AchievementService(access, refresh, awards));
    }

    @AfterEach
    void stopWorkers() {
        if (refresh != null) {
            refresh.close();
        }
    }

    private RedisUtil redis() {
        var redis = mock(RedisUtil.class);
        Map<String, String> keys = new ConcurrentHashMap<>();
        when(redis.setIfAbsent(anyString(), anyString(), anyLong(), any()))
                .thenAnswer(c -> keys.putIfAbsent(c.getArgument(0), c.getArgument(1)) == null);
        doAnswer(c -> keys.put(c.getArgument(0), c.getArgument(1)))
                .when(redis)
                .set(anyString(), anyString(), anyLong(), any());
        when(redis.unlock(anyString(), anyString())).thenAnswer(c -> keys.remove(c.getArgument(0), c.getArgument(1)));
        doAnswer(c -> keys.remove(c.getArgument(0))).when(redis).delete(anyString());
        when(redis.hasKey(anyString())).thenAnswer(c -> keys.containsKey(c.getArgument(0)));
        when(redis.multiGet(anyCollection())).thenAnswer(c -> {
            Collection<String> requested = c.getArgument(0);
            return requested.stream().map(keys::get).toList();
        });
        return redis;
    }

    private static AchievementItemVO item(AchievementOverviewVO view, String code) {
        return view.items().stream()
                .filter(it -> code.equals(it.code()))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void wear_拒绝未获得与不可见徽章且不向其他账号或锁定来源回显() {
        var request = new AchievementWearReq();
        request.setWorn(true);
        controller.refresh("51");
        assertEquals("01", controller.wear("51", "01", request).getData().wornCode());
        assertThrows(IllegalArgumentException.class, () -> controller.wear("52", "01", request));
        assertThrows(IllegalArgumentException.class, () -> controller.wear("51", "02", request));
        assertThrows(IllegalArgumentException.class, () -> controller.wear("51", "1", request));
        assertNull(controller.overview("52").getData().wornCode());
        assertEquals("01", controller.overview("51").getData().wornCode());
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean())).thenReturn(Map.of("/record/read", "/record/read"));
        assertNull(controller.overview("51").getData().wornCode());
        assertThrows(IllegalArgumentException.class, () -> controller.wear("51", "01", request));
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean())).thenReturn(Map.of());
        assertEquals("01", controller.overview("51").getData().wornCode());
        visible.remove("/record/read");
        assertNull(controller.overview("51").getData().wornCode());
        assertThrows(IllegalArgumentException.class, () -> controller.wear("51", "01", request));
    }

    @Test
    void refresh_首次授予过滤隐藏条件并维持已读和账号隔离() {
        var before = controller.overview("51").getData();
        assertEquals(168, before.items().size());
        assertEquals("", item(before, "63").condition());
        assertNull(item(before, "63").target());
        assertNull(item(before, "63").current());
        var response = controller.refresh("51");
        assertEquals(0, response.getCode());
        var view = response.getData();
        assertEquals(past, item(view, "01").unlockedOn());
        assertTrue(item(view, "63").unread());
        assertFalse(item(view, "63").condition().isBlank());
        assertFalse(item(view, "02").unlocked());
        assertEquals(3, item(view, "02").current());
        var mark = new AchievementSeenReq();
        mark.setCodes(List.of("01"));
        controller.seen("52", mark);
        assertTrue(item(controller.overview("51").getData(), "01").unread());
        assertFalse(item(controller.overview("52").getData(), "01").unlocked());
        controller.seen("51", mark);
        controller.seen("51", mark);
        when(local.evaluate(eq(51L), any())).thenReturn(Map.of("01", new AchievementProgress(0, null)));
        view = controller.refresh("51").getData();
        assertTrue(item(view, "01").unlocked());
        assertFalse(item(view, "01").unread());
        assertTrue(item(view, "63").unread());
        mark.setCodes(List.of("01", "01"));
        assertThrows(IllegalArgumentException.class, () -> controller.seen("51", mark));
    }

    @Test
    void refresh_衣橱锁定或无菜单权限不查询衣物且解锁后可整批已读() {
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean())).thenReturn(Map.of("/wardrobe", "/wardrobe"));
        var locked = controller.refresh("51").getData();
        assertEquals("/wardrobe", item(locked, "151").lockedMenuPath());
        assertNull(item(locked, "159").current());
        visible.remove("/wardrobe");
        var hidden = controller.refresh("51").getData();
        assertTrue(hidden.items().stream().noneMatch(it -> it.menuPaths().contains("/wardrobe")));
        verify(wardrobe, never()).garments(anyLong(), any());

        visible.add("/wardrobe");
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean())).thenReturn(Map.of());
        var view = controller.refresh("51").getData();
        verify(wardrobe).garments(eq(51L), any());
        var mark = new AchievementSeenReq();
        mark.setCodes(view.items().stream().map(AchievementItemVO::code).toList());
        assertEquals(168, mark.getCodes().size());
        controller.seen("51", mark);
        assertFalse(item(controller.overview("51").getData(), "01").unread());
    }

    @Test
    void refresh_设备锁定或无权限不读取设备且不影响衣橱() {
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean()))
                .thenReturn(Map.of("/my-hub/device", "/my-hub/device"));
        var locked = controller.refresh("51").getData();
        assertEquals("/my-hub/device", item(locked, "160").lockedMenuPath());
        assertNull(item(locked, "168").current());
        verify(wardrobe).garments(eq(51L), any());
        visible.remove("/my-hub/device");
        var hidden = controller.refresh("51").getData();
        assertTrue(hidden.items().stream().noneMatch(it -> it.menuPaths().contains("/my-hub/device")));
        verify(devices, never()).devices(anyLong(), any());
    }

    @Test
    void overview_授权变化后跨模块和已获快照同样脱敏() {
        controller.refresh("51");
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean()))
                .thenReturn(Map.of("/time/dashboard", "/time/dashboard"));
        var cross = item(controller.overview("51").getData(), "58");
        assertEquals("/time/dashboard", cross.lockedMenuPath());
        assertEquals(
                1,
                cross.menuPaths().stream()
                        .filter("/profile/category-management"::equals)
                        .count());
        assertTrue(cross.menuPaths().containsAll(List.of("/time/dashboard", "/profile/category-management")));
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean())).thenReturn(Map.of("/record/read", "/record/read"));
        var view = controller.overview("51").getData();
        assertFalse(item(view, "01").unlocked());
        assertNull(item(view, "01").unlockedOn());
        assertNull(item(view, "01").current());
        assertEquals("/record/read", item(view, "58").lockedMenuPath());
        var req = new AchievementSeenReq();
        req.setCodes(List.of("01"));
        assertThrows(IllegalArgumentException.class, () -> controller.seen("51", req));
        visible.remove("/record/read");
        assertTrue(controller.overview("51").getData().items().stream()
                .noneMatch(it -> List.of("01", "58", "63").contains(it.code())));
        when(locks.blockedMenus(eq(51L), anySet(), anyBoolean()))
                .thenReturn(Map.of("/profile/achievement", "/profile/achievement"));
        assertThrows(SecondaryLockRequiredException.class, () -> controller.refresh("51"));
        visible.remove("/profile/achievement");
        assertThrows(ResponseStatusException.class, () -> controller.overview("51"));
    }

    @Test
    void start_重复触发去重并丢弃途中换绑的响应() throws Exception {
        when(accounts.keys(51)).thenReturn(Map.of("github", "old"));
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(github.evaluate(eq(51L), any())).thenAnswer(c -> {
            started.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return Map.of("75", new AchievementProgress(1, past));
        });
        var scope = access.resolve(51, true);
        var work = refresh.start(scope);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertTrue(controller.refresh("51").getData().refreshing());
        when(accounts.keys(51)).thenReturn(Map.of("github", "new"));
        release.countDown();
        assertTrue(work.get(5, TimeUnit.SECONDS));
        assertFalse(item(controller.overview("51").getData(), "75").unlocked());
        assertTrue(awards.findByUser(51).stream().noneMatch(a -> "75".equals(a.getBadgeCode())));
        verify(github, times(1)).evaluate(eq(51L), any());
    }

    @Test
    void start_账号切换隔离未获进度且旧徽章永久保留() {
        when(accounts.keys(51)).thenReturn(Map.of("github", "old"));
        when(github.evaluate(eq(51L), any()))
                .thenReturn(Map.of(
                        "75", new AchievementProgress(2, null, past),
                        "76", new AchievementProgress(2, null, past)));
        assertTrue(refresh.start(access.resolve(51, true)).join());
        var view = controller.overview("51").getData();
        assertEquals(2, item(view, "76").current());
        assertEquals(past, item(view, "76").trackingSince());
        assertTrue(item(view, "75").unlocked());
        var awardedOn = awards.findByUser(51).stream()
                .filter(row -> "75".equals(row.getBadgeCode()))
                .findFirst()
                .orElseThrow()
                .getUnlockedAt()
                .toLocalDate();
        assertEquals(awardedOn, item(view, "75").unlockedOn());
        when(accounts.keys(51)).thenReturn(Map.of("github", "new"));
        view = controller.overview("51").getData();
        assertTrue(item(view, "75").unlocked());
        assertEquals(awardedOn, item(view, "75").unlockedOn());
        assertNull(item(view, "76").current());
        assertNull(item(view, "76").trackingSince());
    }

    @Test
    void refreshAll_异常不影响其他用户和来源且不会向前端返回外部错误详情() {
        when(accounts.keys(51)).thenReturn(Map.of("github", "old"));
        when(github.evaluate(eq(51L), any())).thenThrow(new IllegalStateException("sensitive"));
        when(local.evaluate(eq(52L), any())).thenReturn(Map.of("01", new AchievementProgress(1, past)));
        var job = new AchievementJob(awards, access, refresh);
        assertThrows(IllegalStateException.class, job::refreshAll);
        var view = controller.overview("51").getData();
        assertEquals(List.of("github"), view.failedSources());
        assertTrue(item(view, "01").unlocked());
        assertTrue(item(controller.overview("52").getData(), "01").unlocked());
        when(locks.blockedMenus(eq(51L), anySet(), eq(false)))
                .thenReturn(Map.of("/profile/achievement", "/profile/achievement"));
        assertNull(access.resolve(51, false));
    }

    @Test
    void key_微信读书按连接版本隔离而同步时间不影响识别() {
        var account = new UserThirdPartyAccountEntity();
        account.setPlatform("weread");
        account.setMetaFields("{\"connectionVersion\":\"a\"}");
        var key = AchievementAccount.key(account);
        account.setMetaFields("{\"connectionVersion\":\"a\",\"lastSyncTime\":\"now\"}");
        assertEquals(key, AchievementAccount.key(account));
        account.setMetaFields("{\"connectionVersion\":\"b\"}");
        assertFalse(key.equals(AchievementAccount.key(account)));
        var githubAccount = UserThirdPartyAccountEntity.builder()
                .platform("github")
                .platformUsername("sample")
                .build();
        account.setMetaFields("{broken");
        var bindings = mock(IUserThirdPartyAccountService.class);
        when(bindings.listForUser(51)).thenReturn(List.of(account, githubAccount));
        assertEquals(
                Map.of("github", AchievementAccount.key(githubAccount)), new AchievementAccount(bindings).keys(51));
    }
}
