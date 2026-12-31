package top.aiolife.security;

import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.mcp.invoker.McpToolInvoker;
import top.aiolife.mcp.registry.McpToolRegistry;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.entity.UserSecondaryLockMenuEntity;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.service.SecondaryLockPolicy;
import top.aiolife.sso.util.RequestLoginContext;
import top.aiolife.sso.util.SecondaryLockSession;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.pojo.entity.SysMenuEntity;
import top.aiolife.system.service.MenuAccessReader;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SecondaryLockBoundaryTest {
    @Test
    void 每日状态的记录历史与批量入口使用同一把锁() {
        for (String suffix : List.of("", "/123", "/options", "/batch")) {
            assertEquals(
                    Set.of("/record/daily-status"), SecondaryLockPolicy.requestMenus("/daily-status-records" + suffix));
        }
    }

    @Test
    void achievement_图鉴路由受锁且后台回算不复用交互解锁() {
        String path = "/profile/achievement";
        for (String api :
                List.of("/achievements", "/achievements/seen", "/achievements/refresh", "/achievements/01/wear")) {
            assertEquals(Set.of(path), SecondaryLockPolicy.requestMenus(api));
        }
        var locks = mock(UserSecondaryLockMenuMapper.class);
        var menus = mock(ISysMenuMapper.class);
        var parent = new UserSecondaryLockMenuEntity();
        parent.setMenuId(1L);
        var album = new UserSecondaryLockMenuEntity();
        album.setMenuId(2L);
        when(locks.selectForAccessControl(11L)).thenReturn(List.of(parent, album));
        when(menus.selectAllForAccessControl())
                .thenReturn(List.of(menu(1L, null, "/record"), menu(2L, null, path), menu(3L, 1L, "/record/read")));
        var redis = mock(RedisUtil.class);
        String key = SecondaryLockSession.unlockKey(11L, SecondaryLockSession.hash("session-a"), "/record");
        when(redis.hasKey(key)).thenReturn(true);
        var guard = new SecondaryLockGuard(new SecondaryLockMenuResolver(locks, new MenuAccessReader(menus)), redis);
        var sourcePaths = Set.of(path, "/record/read", "/time/time-tracker");
        try (var session = mockStatic(StpUtil.class)) {
            session.when(StpUtil::getTokenValue).thenReturn("session-a");
            assertEquals(Map.of(path, path), guard.blockedMenus(11L, sourcePaths, true));
            assertEquals(Map.of(path, path, "/record/read", "/record"), guard.blockedMenus(11L, sourcePaths, false));
            verify(redis, times(1)).hasKey(key);
        }
    }

    @Test
    void homeSections_摘要接口不绕过首页二级锁() {
        for (String section :
                List.of("memo", "finance/calendar", "income/calendar", "expense/calendar", "video", "device")) {
            assertEquals(Set.of("/", "/workspace"), SecondaryLockPolicy.requestMenus("/home/sections/" + section));
        }
    }

    @Test
    void 购物查重和分类选项受生活用品二级锁保护() {
        for (String path : List.of("/capture/purchase/preview", "/capture/purchase/commit", "/capture/options")) {
            assertTrue(SecondaryLockPolicy.relatedApiMenus(path)
                    .containsAll(Set.of("/household", "/wardrobe", "/my-hub/device")));
        }
        assertEquals(Set.of("/household"), SecondaryLockPolicy.requestMenus("/household/items/123"));
        assertEquals("/household", SecondaryLockPolicy.attachmentMenu("household_item_cover"));
    }

    @Test
    void expenseDevice_关联入口同时保护支出与设备() {
        assertEquals(
                Set.of("/finance/expense", "/my-hub/device"),
                SecondaryLockPolicy.requestMenus("/expense/9223372036854775806/device"));
        assertEquals(Set.of("/finance/expense"), SecondaryLockPolicy.requestMenus("/expense/query"));
    }

    @Test
    void membershipPlatforms_共享目录不触发个人锁且平台管理继承系统管理锁() {
        assertEquals(Set.of("/membership"), SecondaryLockPolicy.requestMenus("/membership/list"));
        assertEquals(Set.of("/membership"), SecondaryLockPolicy.requestMenus("/membership/123"));
        assertTrue(SecondaryLockPolicy.requestMenus("/membership/providers").isEmpty());
        assertTrue(
                SecondaryLockPolicy.requestMenus("/membership/provider-icons").isEmpty());
        assertEquals(Set.of("/system"), SecondaryLockPolicy.requestMenus("/system/wardrobe-categories/123"));
        assertEquals(Set.of("/system"), SecondaryLockPolicy.requestMenus("/system/membership-providers/123"));
    }

    @Test
    void menuMapping_coversRestAliasesAndAllRegisteredTools() {
        assertEquals(Set.of("/record/body-profile"), SecondaryLockPolicy.requestMenus("/body-profile"));
        assertFalse(SecondaryLockPolicy.requestMenus("/body-profile-other").contains("/record/body-profile"));
        for (String path :
                List.of("/tasks", "/tasks/projects", "/tasks/watched", "/tasks/3/state", "/tasks/projects/3/delete")) {
            assertTrue(SecondaryLockPolicy.requestMenus(path).contains("/task/todo"));
        }
        assertTrue(SecondaryLockPolicy.requestMenus("/password/list").contains("/record/password"));
        assertTrue(SecondaryLockPolicy.requestMenus("/dashboard/card/READ").contains("/record/weread"));
        assertFalse(SecondaryLockPolicy.requestMenus("/tasks-other").contains("/task/todo"));
        assertEquals(Set.of("/system"), SecondaryLockPolicy.requestMenus("/timeTrackerCategory/admin/1"));
        assertEquals(Set.of("/profile/category-management"), SecondaryLockPolicy.requestMenus("/timeTrackerCategory"));
        assertEquals(
                Set.of("/profile/category-management"), SecondaryLockPolicy.toolMenus("time_tracker_category_list"));
        for (String path : List.of(
                "/message",
                "/message/unread-count",
                "/api-key/list",
                "/api-key/generate",
                "/api-key/9223372036854775807",
                "/mcp/tools/call")) {
            assertTrue(SecondaryLockPolicy.requestMenus(path).isEmpty());
        }
        assertEquals(Set.of("/task/todo"), SecondaryLockPolicy.toolMenus("task_update"));
        assertEquals(
                Set.of("/time/time-tracker", "/time/dashboard"), SecondaryLockPolicy.toolMenus("time_record_update"));
        assertEquals(
                SecondaryLockPolicy.toolMenus("dashboard_cards"),
                SecondaryLockPolicy.toolMenus("dashboard_pending_reminders"));
        for (String tool : List.of(
                "task_list",
                "task_project_list",
                "task_save",
                "task_update",
                "goal_query",
                "goal_progress_update",
                "time_record_save",
                "time_record_queryByDateRange",
                "time_tracker_category_list",
                "thought_save",
                "b_video_query",
                "b_video_statistics",
                "movie_query",
                "read_record_query",
                "anniversary_query",
                "dashboard_cards",
                "douban_wishlist_add")) {
            assertFalse(SecondaryLockPolicy.toolMenus(tool).contains("/mcp/tools"));
        }
        assertThrows(IllegalArgumentException.class, () -> SecondaryLockPolicy.toolMenus("unmapped_tool"));
    }

    @Test
    void homepageRoutes_preserveTheirBusinessSecondaryLocks() throws Exception {
        var routes = Map.of(
                "/goals/17/pin", "/task/goal",
                "/goals/pinned-order", "/task/goal",
                "/anniversaryRecords/17/pin", "/record/anniversary",
                "/anniversaryRecords/pinned-order", "/record/anniversary",
                "/read-record/page", "/record/read",
                "/movie/page", "/record/movie",
                "/membership/list", "/membership");
        for (var route : routes.entrySet()) {
            assertEquals(Set.of(route.getValue()), SecondaryLockPolicy.requestMenus(route.getKey()));
            var locks = mock(UserSecondaryLockMenuMapper.class);
            var menus = mock(ISysMenuMapper.class);
            var locked = new UserSecondaryLockMenuEntity();
            locked.setMenuId(1L);
            when(locks.selectForAccessControl(11L)).thenReturn(List.of(locked));
            when(menus.selectAllForAccessControl()).thenReturn(List.of(menu(1L, null, route.getValue())));
            var resolver = new SecondaryLockMenuResolver(locks, new MenuAccessReader(menus));
            var redis = mock(RedisUtil.class);
            var interceptor = new SecondaryLockInterceptor(resolver, redis, JsonConfig.apiMapper());
            try (var identity = mockStatic(RequestLoginContext.class);
                    var session = mockStatic(StpUtil.class)) {
                session.when(StpUtil::getTokenValue).thenReturn("session-a");
                identity.when(RequestLoginContext::userIdOrNull).thenReturn(11L);
                var response = new MockHttpServletResponse();
                assertFalse(interceptor.preHandle(
                        new MockHttpServletRequest("PUT", route.getKey()), response, new Object()));
                assertTrue(response.getContentAsString().contains("2001"));
                assertTrue(response.getContentAsString().contains(route.getValue()));
                when(redis.hasKey(SecondaryLockSession.unlockKey(
                                11L, SecondaryLockSession.hash("session-a"), route.getValue())))
                        .thenReturn(true);
                assertTrue(interceptor.preHandle(
                        new MockHttpServletRequest("PUT", route.getKey()),
                        new MockHttpServletResponse(),
                        new Object()));
            }
        }
    }

    @Test
    void parentAndLeafLocks_useDatabaseHierarchyAndSessionUnlockKeys() {
        var locks = mock(UserSecondaryLockMenuMapper.class);
        var menus = mock(ISysMenuMapper.class);
        var parent = new UserSecondaryLockMenuEntity();
        parent.setMenuId(1L);
        var child = new UserSecondaryLockMenuEntity();
        child.setMenuId(2L);
        when(locks.selectForAccessControl(anyLong())).thenReturn(List.of(parent, child));
        when(menus.selectAllForAccessControl())
                .thenReturn(List.of(menu(1L, null, "/record"), menu(2L, 1L, "/my-hub/honor")));
        var resolver = new SecondaryLockMenuResolver(locks, new MenuAccessReader(menus));
        assertEquals(Set.of("/record", "/my-hub/honor"), resolver.findMatchedPaths(11L, "/honorRecords/7"));
        assertEquals(Set.of("/record", "/my-hub/honor"), resolver.findLockedMenus(11L, Set.of("/my-hub/honor")));
        var redis = mock(RedisUtil.class);
        String hash = SecondaryLockSession.hash("session-a");
        when(redis.hasKey(SecondaryLockSession.unlockKey(11L, hash, "/record"))).thenReturn(true);
        var guard = new SecondaryLockGuard(resolver, redis);
        try (var session = mockStatic(StpUtil.class)) {
            session.when(StpUtil::getTokenValue).thenReturn("session-a");
            assertThrows(SecondaryLockRequiredException.class, () -> guard.checkMenus(11L, "/my-hub/honor"));
            when(redis.hasKey(SecondaryLockSession.unlockKey(11L, hash, "/my-hub/honor")))
                    .thenReturn(true);
            assertDoesNotThrow(() -> guard.checkMenus(11L, "/my-hub/honor"));
        }
    }

    @Test
    void interceptor_normalizesEncodedAndMatrixPathsAndReturnsActualMenu() throws Exception {
        for (String uri : List.of("/api/tasks", "/api/%74asks", "/api/tasks;x=1")) {
            var resolver = mock(SecondaryLockMenuResolver.class);
            var redis = mock(RedisUtil.class);
            when(resolver.findMatchedPaths(11L, "/tasks")).thenReturn(Set.of("/task/todo"));
            var interceptor = new SecondaryLockInterceptor(resolver, redis, JsonConfig.apiMapper());
            try (var identity = mockStatic(RequestLoginContext.class);
                    var session = mockStatic(StpUtil.class)) {
                session.when(StpUtil::getTokenValue).thenReturn("session-a");
                identity.when(RequestLoginContext::userIdOrNull).thenReturn(11L);
                var response = new MockHttpServletResponse();
                assertFalse(interceptor.preHandle(new MockHttpServletRequest("GET", uri), response, new Object()));
                assertTrue(response.getContentAsString().contains("/task/todo"));
                assertTrue(response.getContentAsString().contains("2001"));
            }
        }
    }

    @Test
    void mcpDenial_happensBeforeToolInvocation() throws Exception {
        var guard = mock(SecondaryLockGuard.class);
        doThrow(new SecondaryLockRequiredException("/task/todo")).when(guard).checkTool("task_list");
        var invoker = new McpToolInvoker(JsonConfig.apiMapper(), mock(jakarta.validation.Validator.class), guard);
        var target = new DummyTool();
        var tool = new McpToolRegistry.RegisteredMcpTool(
                "task_list", "dummy", target, DummyTool.class.getMethod("run"), null, null);
        var result = invoker.invoke(tool, Map.of(), null, null, null);
        assertTrue(result.isError());
        assertFalse(target.called);
        verify(guard).checkTool("task_list");
    }

    private static SysMenuEntity menu(Long id, Long parent, String path) {
        var menu = new SysMenuEntity();
        menu.setId(id);
        menu.setParentId(parent);
        menu.setPath(path);
        return menu;
    }

    public static class DummyTool {
        boolean called;

        public String run() {
            called = true;
            return "private";
        }
    }
}
