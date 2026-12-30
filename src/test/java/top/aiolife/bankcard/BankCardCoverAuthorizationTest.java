package top.aiolife.bankcard;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import top.aiolife.bankcard.api.BankCardCoverTemplateAdminController;
import top.aiolife.bankcard.pojo.req.BankCardMoveReq;
import top.aiolife.bankcard.service.BankCardCoverTemplateService;
import top.aiolife.bankcard.service.BankCardOrderService;
import top.aiolife.bankcard.service.BankCardService;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.web.CurrentUserIdArgumentResolver;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.support.SaTokenServletFixture;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 真实 Sa-Token 登录会话、角色注解与 MVC 拦截器；仅存储服务及角色数据源模拟。 */
class BankCardCoverAuthorizationTest {
    private final SaTokenServletFixture servlet = new SaTokenServletFixture();
    private MockMvc mvc;
    private BankCardOrderService orderService;
    private BankCardCoverTemplateService service;
    private StpInterface roles;
    private IAttachmentService files;
    private final StpLogic previousLogic = StpUtil.getStpLogic();
    private final PreviousState previous = new PreviousState();

    private static class PreviousState {
        final SaTokenDao dao = SaManager.getSaTokenDao();
        final StpInterface roles = SaManager.getStpInterface();
    }

    @BeforeEach
    void setup() throws Exception {
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        roles = mock(StpInterface.class);
        when(roles.getRoleList(any(), any()))
                .thenAnswer(call -> List.of("1".equals(call.getArgument(0).toString()) ? "admin" : "user"));
        SaManager.setStpInterface(roles);
        StpUtil.setStpLogic(new StpLogic("login")
                .setConfig(new SaTokenConfig()
                        .setTokenName("Authorization")
                        .setTokenPrefix("Bearer")
                        .setIsReadCookie(false)));
        orderService = mock(BankCardOrderService.class);
        service = mock(BankCardCoverTemplateService.class);
        when(service.list()).thenReturn(List.of());
        files = mock(IAttachmentService.class);
        mvc = MockMvcBuilders.standaloneSetup(new BankCardCoverTemplateAdminController(
                        orderService, service, mock(BankCardService.class), files))
                .addFilters(servlet.install())
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setControllerAdvice(new ExceptionHandle())
                .addInterceptors(new SaInterceptor(handler -> StpUtil.checkLogin()))
                .build();
    }

    @AfterEach
    void restore() {
        StpUtil.setStpLogic(previousLogic);
        servlet.close();
        SaManager.setSaTokenDao(previous.dao);
        SaManager.setStpInterface(previous.roles);
    }

    @Test
    void 管理端全部操作拒绝普通用户且不调用服务() throws Exception {
        String token = StpUtil.getStpLogic().createLoginSession(2L);
        for (var req : List.of(
                get("/system/bank-card-covers"),
                get("/system/bank-card-covers/page"),
                get("/system/bank-card-covers/banks"),
                post("/system/bank-card-covers").contentType("application/json").content("{}"),
                put("/system/bank-card-covers/1")
                        .contentType("application/json")
                        .content("{}"),
                put("/system/bank-card-covers/order")
                        .contentType("application/json")
                        .content("{\"id\":1,\"targetId\":2,\"after\":true}"),
                put("/system/bank-card-covers/1/enabled")
                        .contentType("application/json")
                        .content("{\"isEnabled\":0}"),
                delete("/system/bank-card-covers/1"),
                multipart("/system/bank-card-covers/upload").file("file", new byte[] {1}))) {
            mvc.perform(req.header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.code").value(Matchers.not(0)));
        }
        verifyNoInteractions(service, files, orderService);
    }

    @Test
    void 管理员排序传递当前用户且拒绝缺失或非法位置参数() throws Exception {
        String token = StpUtil.getStpLogic().createLoginSession(1L);
        mvc.perform(put("/system/bank-card-covers/order")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("{\"id\":\"9007199254740993\",\"targetId\":\"9007199254740994\",\"after\":false}"))
                .andExpect(jsonPath("$.code").value(0));
        verify(orderService).moveCover(eq(1L), eq(new BankCardMoveReq(9007199254740993L, 9007199254740994L, false)));
        clearInvocations(orderService);
        for (String body : List.of("{}", "{\"id\":0,\"targetId\":2,\"after\":true}", "{\"id\":1,\"targetId\":2}")) {
            mvc.perform(put("/system/bank-card-covers/order")
                            .header("Authorization", "Bearer " + token)
                            .contentType("application/json")
                            .content(body))
                    .andExpect(jsonPath("$.code").value(Matchers.not(0)));
        }
        verifyNoInteractions(orderService);
    }

    @Test
    void 管理员可读但匿名不可读() throws Exception {
        mvc.perform(get("/system/bank-card-covers")).andExpect(status().isUnauthorized());
        String token = StpUtil.getStpLogic().createLoginSession(1L);
        mvc.perform(get("/system/bank-card-covers").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.code").value(0));
        verify(service).list();
    }
}
