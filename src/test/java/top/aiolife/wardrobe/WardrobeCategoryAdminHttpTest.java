package top.aiolife.wardrobe;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.web.CurrentUserIdArgumentResolver;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.support.SaTokenServletFixture;
import top.aiolife.wardrobe.api.WardrobeCategoryAdminController;
import top.aiolife.wardrobe.service.IWardrobeCategoryService;

import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用生产 SaTokenConfig 路由规则、真实登录会话和角色校验。 */
class WardrobeCategoryAdminHttpTest {
    private final SaTokenServletFixture servlet = new SaTokenServletFixture();
    private MockMvc mvc;
    private IWardrobeCategoryService service;
    private ApiKeyInterceptor keys;
    private SecondaryLockInterceptor locks;
    private UserLastActiveInterceptor activity;
    private AccountStatusGuard accounts;
    private final StpLogic previousLogic = StpUtil.getStpLogic();
    private final SaTokenDao previousDao = SaManager.getSaTokenDao();
    private final StpInterface previousRoles = SaManager.getStpInterface();

    @BeforeEach
    void setup() throws Exception {
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        StpInterface roles = mock(StpInterface.class);
        when(roles.getRoleList(any(), any()))
                .thenAnswer(call -> List.of("1".equals(call.getArgument(0).toString()) ? "admin" : "user"));
        SaManager.setStpInterface(roles);
        StpUtil.setStpLogic(new StpLogic("login")
                .setConfig(new SaTokenConfig()
                        .setTokenName("Authorization")
                        .setTokenPrefix("Bearer")
                        .setIsReadCookie(false)));
        keys = mock(ApiKeyInterceptor.class);
        locks = mock(SecondaryLockInterceptor.class);
        activity = mock(UserLastActiveInterceptor.class);
        accounts = mock(AccountStatusGuard.class);
        when(keys.preHandle(any(), any(), any())).thenReturn(true);
        when(locks.preHandle(any(), any(), any())).thenReturn(true);
        when(activity.preHandle(any(), any(), any())).thenReturn(true);
        var registry = new TestRegistry();
        new top.aiolife.config.SaTokenConfig(keys, locks, activity, accounts).addInterceptors(registry);
        service = mock(IWardrobeCategoryService.class);
        when(service.listPresets()).thenReturn(List.of());
        mvc = MockMvcBuilders.standaloneSetup(new WardrobeCategoryAdminController(service))
                .addFilters(servlet.install())
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setControllerAdvice(new ExceptionHandle())
                .addInterceptors(registry.interceptors())
                .build();
    }

    @AfterEach
    void restore() {
        StpUtil.setStpLogic(previousLogic);
        servlet.close();
        SaManager.setSaTokenDao(previousDao);
        SaManager.setStpInterface(previousRoles);
    }

    private static class TestRegistry extends InterceptorRegistry {
        HandlerInterceptor[] interceptors() {
            return getInterceptors().toArray(HandlerInterceptor[]::new);
        }
    }

    @Test
    void 公共分类读写仅管理员可用且名称必填() throws Exception {
        String path = "/system/wardrobe-categories";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        String user = "Bearer " + StpUtil.getStpLogic().createLoginSession(2L);
        for (var request : List.of(get(path), post(path), put(path + "/1"), delete(path + "/1"))) {
            mvc.perform(request.header("Authorization", user)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"上衣\"}"))
                    .andExpect(jsonPath("$.code").value(not(0)));
        }
        verifyNoInteractions(service);
        String admin = "Bearer " + StpUtil.getStpLogic().createLoginSession(1L);
        mvc.perform(post(path)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \"}"))
                .andExpect(jsonPath("$.code").value(not(0)));
        verifyNoInteractions(service);
        mvc.perform(get(path).header("Authorization", admin))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(put(path + "/9007199254740993")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"上衣\"}"))
                .andExpect(jsonPath("$.code").value(0));
        verify(service).savePreset(eq(1L), eq(9007199254740993L), any());
    }
}
