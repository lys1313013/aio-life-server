package top.aiolife.system.service;

import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import top.aiolife.core.web.CurrentUserIdArgumentResolver;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.service.IUserService;
import top.aiolife.system.api.MenuController;
import top.aiolife.system.pojo.vo.MenuRouteVO;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MenuVisualHttpTest {
    @Test
    void 视觉接口使用登录身份与客户端且保留字符串菜单ID() throws Exception {
        var menus = mock(IMenuService.class);
        var users = mock(UserMapper.class);
        var reading = new MenuRouteVO();
        reading.setId(9007199254740993L);
        reading.setPath("/record/read");
        reading.setMeta(Map.of("icon", "lucide:library"));
        reading.setIconColor("#427B8F");
        when(menus.getMenuVisualNavigation(7L, List.of("user"), MenuClient.MOBILE))
                .thenReturn(new IMenuService.MenuVisualNavigation(List.of(reading), List.of("/coding/github")));
        var service = new MenuVisualService(menus, users);
        var mvc = MockMvcBuilders.standaloneSetup(new MenuController(menus, mock(IUserService.class), service))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .build();
        try (MockedStatic<StpUtil> login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            login.when(StpUtil::getLoginIdAsString).thenReturn("7");
            mvc.perform(get("/menu/visuals").param("client", "mobile").param("userId", "8"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(
                            jsonPath("$.data.cards['section.reading'].menuId").value("9007199254740993"))
                    .andExpect(jsonPath("$.data.cards['section.reading'].icon").value("lucide:library"))
                    .andExpect(jsonPath("$.data.cards['section.reading'].iconColor")
                            .value("#427B8F"))
                    .andExpect(jsonPath("$.data.bindingRequiredPaths[0]").value("/coding/github"));
            verify(users).selectById(7L);
            verify(users, never()).selectById(8L);
        }
    }
}
