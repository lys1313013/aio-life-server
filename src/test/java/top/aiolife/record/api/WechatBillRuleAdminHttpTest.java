package top.aiolife.record.api;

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
import top.aiolife.record.pojo.req.WechatBillRuleUpdateReq;
import top.aiolife.record.service.WechatBillRuleService;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.support.SaTokenServletFixture;

import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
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
class WechatBillRuleAdminHttpTest {
    private final SaTokenServletFixture servlet = new SaTokenServletFixture();
    private MockMvc mvc;
    private WechatBillRuleService service;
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
        service = mock(WechatBillRuleService.class);

        mvc = MockMvcBuilders.standaloneSetup(
                        new WechatBillRuleAdminController(service), new WechatBillRuleController(service))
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
    void 登录用户可读导入规则但只有管理员可维护且关键词必填() throws Exception {
        String path = "/system/wechat-bill-rules";
        String read = "/bill-import/wechat-rules";
        String body = "{\"keyword\":\"滴滴出行\",\"expenseTypeId\":\"9007199254740995\"}";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(read)).andExpect(status().isUnauthorized());
        String user = "Bearer " + StpUtil.getStpLogic().createLoginSession(2L);
        for (var request :
                List.of(get(path), get(path + "/expense-types"), post(path), put(path + "/1"), delete(path + "/1"))) {
            mvc.perform(request.header("Authorization", user)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(jsonPath("$.code").value(not(0)));
        }
        String admin = "Bearer " + StpUtil.getStpLogic().createLoginSession(1L);
        mvc.perform(post(path)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("滴滴出行", "   ")))
                .andExpect(jsonPath("$.code").value(not(0)));
        verifyNoInteractions(service);
        mvc.perform(get(read).header("Authorization", user))
                .andExpect(jsonPath("$.code").value(0));
        verify(service).listRules(false);
        mvc.perform(get(path).header("Authorization", admin))
                .andExpect(jsonPath("$.code").value(0));
        verify(service).listRules(true);
        mvc.perform(put(path + "/9007199254740993")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(jsonPath("$.code").value(0));
        var update = new WechatBillRuleUpdateReq();
        update.setKeyword("滴滴出行");
        update.setExpenseTypeId(9007199254740995L);
        verify(service).update(9007199254740993L, update, 1L);
    }
}
