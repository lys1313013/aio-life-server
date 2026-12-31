package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.DatabindException;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.entity.UserSecondaryLockMenuEntity;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.mapper.UserMenuHiddenMapper;
import top.aiolife.system.pojo.req.MenuSaveReq;
import top.aiolife.system.service.impl.MenuServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MenuClientStatusTest {
    private SqlSession session;
    private JdbcTemplate jdbc;
    private MenuServiceImpl service;
    private final UserThirdPartyAccountMapper accountMapper = mock(UserThirdPartyAccountMapper.class);
    private ISysMenuMapper mapper;
    private SecondaryLockMenuResolver locks;

    @BeforeEach
    void setup() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:menu_client_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE sys_menu (
                    id BIGINT PRIMARY KEY, parent_id BIGINT, name VARCHAR(64), path VARCHAR(255),
                    component VARCHAR(255), redirect VARCHAR(255), search_keywords VARCHAR(4000) DEFAULT '[]', icon_color VARCHAR(7), meta VARCHAR(2000),
                    roles VARCHAR(255), sort_order INT, visible_clients INT NOT NULL DEFAULT 3, is_deleted INT,
                    create_user BIGINT, update_user BIGINT, create_time TIMESTAMP, update_time TIMESTAMP)
                """);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(ISysMenuMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(config);
        session = factory.getObject().openSession(true);
        mapper = session.getMapper(ISysMenuMapper.class);
        var lockMapper = mock(UserSecondaryLockMenuMapper.class);
        var lock = new UserSecondaryLockMenuEntity();
        lock.setMenuId(1L);
        when(lockMapper.selectForAccessControl(7L)).thenReturn(List.of(lock));
        var reader = new MenuAccessReader(mapper);
        service = new MenuServiceImpl(mapper, accountMapper, JsonConfig.apiMapper(), reader);
        locks = new SecondaryLockMenuResolver(lockMapper, reader);
        jdbc.update("""
                INSERT INTO sys_menu(id,parent_id,name,path,component,sort_order,visible_clients,is_deleted) VALUES
                (1,NULL,'Group','/group','BasicLayout',0,2,0),
                (2,1,'Child','/group/child','sample/index',0,3,0),
                (3,NULL,'Web','/web','sample/index',0,1,0),
                (4,NULL,'Neither','/neither','sample/index',0,0,0),
                (5,NULL,'Removed','/removed','sample/index',0,3,1)
                """);
    }

    @AfterEach
    void close() {
        session.close();
        jdbc.execute("DROP ALL OBJECTS");
    }

    @Test
    void 固定入口不能通过新增或修改重新注册为菜单() {
        for (String path : List.of(
                "/mcp/tools",
                "/mcp/api-keys",
                "/message",
                "/time/my-categories",
                "/my-hub/exercise/category-config",
                "/time/category-admin",
                "/system/wardrobe-categories")) {
            var request = new MenuSaveReq();
            request.setName("FixedEntry");
            request.setPath(path);
            assertThrows(IllegalArgumentException.class, () -> service.create(request, 7L));
            assertThrows(IllegalArgumentException.class, () -> service.update(2L, request, 7L));
        }
        assertEquals("/group/child", mapper.selectById(2L).getPath());
    }

    @Test
    void 搜索词按授权下发且支持去重省略清空和版本校验() throws Exception {
        var json = JsonConfig.apiMapper();
        var request = json.readValue("""
                {"searchKeywords":["  记账 ","记账","ＶＩＰ","vip"]}
                """, MenuSaveReq.class);
        var expected = List.of("记账", "VIP");
        assertEquals(expected, service.update(2L, request, 7L).getSearchKeywords());
        assertEquals(expected, service.update(2L, new MenuSaveReq(), 7L).getSearchKeywords());
        var roles = List.of("user");
        assertEquals(
                expected,
                service.getAccessibleMenuTree(7L, roles, MenuClient.MOBILE)
                        .getFirst()
                        .getChildren()
                        .getFirst()
                        .getSearchKeywords());
        var first = service.searchKeywords(7L, roles, MenuClient.MOBILE, null);
        assertEquals(expected, first.items().getLast().searchKeywords());
        assertNull(service.searchKeywords(7L, roles, MenuClient.MOBILE, first.version())
                .items());
        assertEquals(
                "3",
                service.searchKeywords(7L, roles, MenuClient.WEB, first.version())
                        .items()
                        .getFirst()
                        .menuId());
        request.setSearchKeywords(List.of());
        assertEquals(List.of(), service.update(2L, request, 7L).getSearchKeywords());
        var cleared = service.searchKeywords(7L, roles, MenuClient.MOBILE, first.version());
        assertEquals(List.of(), cleared.items().getLast().searchKeywords());
        jdbc.update("UPDATE sys_menu SET roles='admin' WHERE id=1");
        assertTrue(service.searchKeywords(7L, roles, MenuClient.MOBILE, cleared.version())
                .items()
                .isEmpty());
        request.setSearchKeywords(List.of(" "));
        assertThrows(IllegalArgumentException.class, () -> service.update(2L, request, 7L));
        for (String value : List.of("null", "[null]")) {
            assertThrows(
                    DatabindException.class,
                    () -> json.readValue("{\"searchKeywords\":" + value + "}", MenuSaveReq.class));
        }
    }

    @Test
    void 局部更新保留父级角色和排序且显式清空可空字段() throws Exception {
        jdbc.update(
                "UPDATE sys_menu SET roles='admin', sort_order=9, icon_color='#427bea', redirect='/old', meta=? WHERE id=2",
                "{\"title\":\"Child\"}");
        var json = JsonConfig.apiMapper();
        var saved = service.update(2L, json.readValue("{\"name\":\"Edited\"}", MenuSaveReq.class), 7L);
        assertEquals(1L, saved.getParentId());
        assertEquals("admin", saved.getRoles());
        assertEquals(9, saved.getSortOrder());
        assertEquals("#427bea", saved.getIconColor());
        assertEquals("sample/index", saved.getComponent());
        assertEquals("/old", saved.getRedirect());
        assertEquals("Child", saved.getMeta().get("title"));
        service.update(2L, json.readValue("""
                {"parentId":null,"roles":null,"component":null,"redirect":null,"meta":null,
                 "iconColor":null,"sortOrder":0,"visibleClients":0}
                """, MenuSaveReq.class), 7L);
        var row = mapper.selectById(2L);
        assertEquals("Edited", row.getName());
        assertNull(row.getParentId());
        assertNull(row.getRoles());
        assertNull(row.getComponent());
        assertNull(row.getRedirect());
        assertNull(row.getMeta());
        assertNull(row.getIconColor());
        assertEquals(0, row.getSortOrder());
        assertEquals(0, row.getVisibleClients());
        for (String key : List.of("name", "path", "sortOrder", "visibleClients")) {
            assertThrows(DatabindException.class, () -> json.readValue("{\"" + key + "\":null}", MenuSaveReq.class));
        }
    }

    @Test
    void 批量角色路径逐端检查父链且无需读取绑定状态() {
        jdbc.update("UPDATE sys_menu SET meta=? WHERE id=2", "{\"requiredBindingPlatform\":\"github\"}");
        assertEquals(Set.of("/web", "/group", "/group/child"), service.getRoleMenuPaths(List.of("user")));
        jdbc.update("UPDATE sys_menu SET visible_clients=1 WHERE id=2");
        assertEquals(Set.of("/web", "/group"), service.getRoleMenuPaths(List.of("user")));
        jdbc.update("UPDATE sys_menu SET visible_clients=3, roles='admin' WHERE id=1");
        assertEquals(Set.of("/web"), service.getRoleMenuPaths(List.of("user")));
        assertEquals(Set.of("/web", "/group", "/group/child"), service.getRoleMenuPaths(List.of("admin")));
        verifyNoInteractions(accountMapper);
    }

    @Test
    void 分端过滤父级角色及删除状态并用于快捷菜单() {
        assertEquals(
                List.of("/web"),
                service.getAccessibleMenuTree(7L, List.of("user"), MenuClient.WEB).stream()
                        .map(m -> m.getPath())
                        .toList());
        var mobile = service.getAccessibleMenuTree(7L, List.of("user"), MenuClient.MOBILE);
        assertEquals("/group", mobile.getFirst().getPath());
        assertEquals("/group/child", mobile.getFirst().getChildren().getFirst().getPath());
        assertEquals(
                List.of(2L),
                service.listAccessibleLeaves(7L, List.of("user"), MenuClient.MOBILE).stream()
                        .map(m -> m.get("menuId"))
                        .toList());
        jdbc.update("UPDATE sys_menu SET roles='admin' WHERE id=1");
        assertTrue(service.getAccessibleMenuIds(7L, List.of("user"), MenuClient.MOBILE)
                .isEmpty());
        assertEquals(
                2,
                service.getAccessibleMenuIds(7L, List.of("admin"), MenuClient.MOBILE)
                        .size());
        assertEquals(
                4,
                service.getAdminMenuTree().stream()
                        .mapToInt(m -> 1
                                + (m.getChildren() == null ? 0 : m.getChildren().size()))
                        .sum());
    }

    @Test
    void 移动端时迹卡片跟随仅在Web展示的菜单且不增加导航入口() {
        jdbc.update("""
                INSERT INTO sys_menu(id,parent_id,name,path,component,sort_order,visible_clients,is_deleted,meta,icon_color) VALUES
                (1300,NULL,'TimeManagement','/time','BasicLayout',2,3,0,'{"icon":"mdi:clock-outline"}',NULL),
                (1301,1300,'TimeTracker','/time/time-tracker','time/time-tracker/index',0,1,0,'{"icon":"mdi:history"}','#4776ed')
                """);
        var visuals = new MenuVisualService(service, mock(UserMapper.class));
        var mobile = visuals.get(7L, MenuClient.MOBILE);
        var time = mobile.cards().get("section.time");
        assertEquals("1301", time.menuId());
        assertEquals("mdi:history", time.icon());
        assertEquals("#4776ed", time.iconColor());
        assertEquals(visuals.get(7L, MenuClient.WEB).cards().get("section.time"), time);
        assertTrue(mobile.menus().stream().noneMatch(menu -> "1301".equals(menu.menuId())));
        assertFalse(service.getAccessibleMenuIds(7L, List.of("user"), MenuClient.MOBILE)
                .contains(1301L));

        jdbc.update("UPDATE sys_menu SET meta=?, icon_color=NULL WHERE id=1301", "{\"icon\":\"lucide:clock\"}");
        var updated = visuals.get(7L, MenuClient.MOBILE).cards().get("section.time");
        assertEquals("lucide:clock", updated.icon());
        assertNull(updated.iconColor());

        jdbc.update("UPDATE sys_menu SET roles='admin' WHERE id=1300");
        assertEquals(
                MenuVisualService.DEFAULT,
                visuals.get(7L, MenuClient.MOBILE).cards().get("section.time"));
        jdbc.update("UPDATE sys_menu SET roles=NULL WHERE id=1300");
        service.updateVisibleClients(1301L, 0, 7L);
        assertEquals(
                MenuVisualService.DEFAULT,
                visuals.get(7L, MenuClient.MOBILE).cards().get("section.time"));
    }

    @Test
    void 个人绑定筛选树和候选且保留菜单锁配置() {
        jdbc.update("UPDATE sys_menu SET meta=? WHERE id=2", "{\"requiredBindingPlatform\":\"github\"}");
        jdbc.update("UPDATE sys_menu SET visible_clients=3 WHERE id=1");
        when(accountMapper.selectBoundPlatformsForNavigation(7L))
                .thenReturn(List.of("github"))
                .thenReturn(List.of());
        for (var client : MenuClient.values()) {
            var otherUser = service.getMenuVisualNavigation(8L, List.of("user"), client);
            assertEquals(List.of("/group/child"), otherUser.bindingRequiredPaths());
            assertFalse(service.getAccessibleMenuTree(8L, List.of("user"), client).stream()
                    .anyMatch(menu -> menu.getPath().equals("/group")));
            assertTrue(service.listAccessibleLeaves(8L, List.of("user"), client).stream()
                    .noneMatch(menu -> menu.get("path").equals("/group/child")));
        }
        var bound = service.getAccessibleMenuTree(7L, List.of("user"), MenuClient.MOBILE);
        assertEquals("/group/child", bound.getFirst().getChildren().getFirst().getPath());
        assertEquals(
                List.of("/group/child"),
                service.getMenuVisualNavigation(7L, List.of("user"), MenuClient.MOBILE)
                        .bindingRequiredPaths());
        assertEquals(Set.of("/group"), locks.findMatchedPaths(7L, "/group/child"));
        assertTrue(service.getAdminMenuTree().stream()
                .anyMatch(menu -> menu.getPath().equals("/group")));
        jdbc.update("UPDATE sys_menu SET roles='admin' WHERE id=1");
        assertTrue(service.getMenuVisualNavigation(8L, List.of("user"), MenuClient.MOBILE)
                .bindingRequiredPaths()
                .isEmpty());
    }

    @Test
    void 菜单绑定平台须为已登记的平台并保留其他元数据() throws Exception {
        var req = new MenuSaveReq();
        req.setName("New");
        req.setPath("/new");
        req.setMeta(Map.of("requiredBindingPlatform", List.of("github")));
        assertThrows(IllegalArgumentException.class, () -> service.create(req, 7L));
        req.setMeta(Map.of("requiredBindingPlatform", "invalid"));
        assertThrows(IllegalArgumentException.class, () -> service.create(req, 7L));
        req.setMeta(Map.of("requiredBindingPlatform", "duolingo", "title", "多邻国"));
        var saved = service.create(req, 7L);
        assertEquals(req.getMeta(), saved.getMeta());
        req.setMeta(Map.of("title", "多邻国"));
        assertEquals(req.getMeta(), service.update(saved.getId(), req, 7L).getMeta());
    }

    @Test
    void 单字段更新保留菜单其他属性且任何展示组合都不能绕过二级锁() {
        for (int mask : List.of(0, 1, 2, 3)) {
            var saved = service.updateVisibleClients(1L, mask, 7L);
            assertEquals(mask, saved.getVisibleClients());
            assertEquals("Group", saved.getName());
            assertEquals(7L, mapper.selectById(1L).getUpdateUser());
            assertEquals(java.util.Set.of("/group"), locks.findMatchedPaths(7L, "/group/child"));
            for (MenuClient client : MenuClient.values()) {
                boolean visible = client.isVisible(mask);
                assertEquals(
                        visible,
                        service.getAccessibleMenuIds(7L, List.of("user"), client)
                                .contains(2L));
                assertEquals(
                        visible,
                        service.listAccessibleLeaves(7L, List.of("user"), client).stream()
                                .anyMatch(menu -> menu.get("menuId").equals(2L)));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> service.updateVisibleClients(1L, 4, 7L));
        assertThrows(IllegalArgumentException.class, () -> service.updateVisibleClients(999L, 1, 7L));
    }

    @Test
    void 新增默认双端展示且缺省更新保留原位掩码() throws Exception {
        var req = new MenuSaveReq();
        req.setName("New");
        req.setPath("/new");
        var created = service.create(req, 7L);
        assertEquals(3, created.getVisibleClients());
        service.updateVisibleClients(created.getId(), 0, 7L);
        assertEquals(0, service.update(created.getId(), req, 7L).getVisibleClients());
        for (int mask : List.of(0, 1, 2, 3)) {
            req.setVisibleClients(mask);
            assertEquals(mask, service.update(created.getId(), req, 7L).getVisibleClients());
        }
        for (int invalid : List.of(-1, 4, 5)) {
            req.setVisibleClients(invalid);
            assertThrows(IllegalArgumentException.class, () -> service.update(created.getId(), req, 7L));
        }
        assertEquals(MenuClient.MOBILE, MenuClient.parse("mobile"));
        assertThrows(IllegalArgumentException.class, () -> MenuClient.parse("unknown"));
    }

    @Test
    void 隐藏父级后个人目录不保留空分组() {
        var users = mock(UserMapper.class);
        var user = new UserEntity();
        user.setId(7L);
        user.setRole("user");
        when(users.selectById(7L)).thenReturn(user);
        var hidden = mock(UserMenuHiddenMapper.class);
        when(hidden.selectHiddenMenuIds(7L)).thenReturn(List.of());
        var preferences = new UserMenuPreferenceService(service, users, hidden);
        service.updateVisibleClients(1L, 1, 7L);
        assertTrue(preferences.get(7L, MenuClient.MOBILE).menus().isEmpty());
        assertFalse(preferences.get(7L, MenuClient.WEB).menus().isEmpty());
    }
}
