package top.aiolife.system.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.web.CurrentUserIdArgumentResolver;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.sso.service.IUserService;
import top.aiolife.support.PostgresFixture;
import top.aiolife.system.api.MenuController;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.pojo.req.MenuSaveReq;
import top.aiolife.system.service.impl.MenuServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MenuSearchKeywordsIntegrationTest {
    @Test
    void 真实数据库写入后按当前用户和展示端校验版本并清空别名() throws Exception {
        var config = new MybatisConfiguration();
        config.addMapper(ISysMenuMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(PostgresFixture.create());
        factory.setConfiguration(config);
        var mapper = new SqlSessionTemplate(factory.getObject()).getMapper(ISysMenuMapper.class);
        var service = new MenuServiceImpl(
                mapper, mock(UserThirdPartyAccountMapper.class), JsonConfig.apiMapper(), new MenuAccessReader(mapper));
        var req = new MenuSaveReq();
        req.setPath("/sample-search");
        req.setName("Search");
        req.setComponent("sample/index");
        req.setRoles("fixture");
        req.setVisibleClients(2);
        req.setSearchKeywords(List.of(" 记账 ", "记一笔"));
        var id = service.create(req, 7L).getId();
        assertEquals(List.of("记账", "记一笔"), mapper.selectById(id).getSearchKeywords());
        var users = mock(IUserService.class);
        when(users.listRoles(7L)).thenReturn(List.of("fixture"));
        var mvc = MockMvcBuilders.standaloneSetup(new MenuController(service, users, mock(MenuVisualService.class)))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .build();
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("7");
            login.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            var first = service.searchKeywords(7L, List.of("fixture"), MenuClient.MOBILE, null);
            String selected = "$.data.items[?(@.menuId == '" + id + "')]";
            mvc.perform(get("/menu/search-keywords").param("client", "mobile"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath(selected + ".searchKeywords[0]").value("记账"));
            mvc.perform(get("/menu/search-keywords").param("client", "web"))
                    .andExpect(jsonPath(selected).isEmpty());
            mvc.perform(get("/menu/search-keywords").param("client", "mobile").param("version", first.version()))
                    .andExpect(jsonPath("$.data.version").value(first.version()))
                    .andExpect(jsonPath("$.data.items").doesNotExist());
            var clear = new MenuSaveReq();
            clear.setSearchKeywords(List.of());
            service.update(id, clear, 7L);
            assertEquals(List.of(), mapper.selectById(id).getSearchKeywords());
            mvc.perform(get("/menu/search-keywords").param("client", "mobile").param("version", first.version()))
                    .andExpect(jsonPath(selected).isNotEmpty())
                    .andExpect(jsonPath(selected + ".searchKeywords[0]").isEmpty());
        }
    }
}
