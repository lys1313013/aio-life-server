package top.aiolife.mcp.config;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.spring.SaTokenContextRegister;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import top.aiolife.config.SaTokenConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.docs.service.ApiSkill;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.pojo.entity.ApiKeyEntity;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.sso.service.IApiKeyLogService;
import top.aiolife.sso.service.IApiKeyService;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.service.UserLastActiveStore;
import top.aiolife.sso.util.SecondaryLockSession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用实际 MVC 路由和 Sa-Token 拦截链，凭据查询与用户数据使用隔离夹具。 */
@WebMvcTest
@ContextConfiguration(classes = McpSkillAuthTest.App.class)
class McpSkillAuthTest {
    /** 仅由本测试显式加载，避免被其他 MCP 夹具的组件扫描注册。 */
    @ComponentScan("top.aiolife.mcp")
    @Import({
        ApiSkill.class,
        SaTokenConfig.class,
        SaTokenContextRegister.class,
        ExceptionHandle.class,
        ApiKeyInterceptor.class,
        SecondaryLockInterceptor.class,
        UserLastActiveInterceptor.class
    })
    static class App {}

    @Autowired
    MockMvc mvc;

    @MockitoBean
    IApiKeyService keys;

    @MockitoBean
    IApiKeyLogService logs;

    @MockitoBean
    AccountStatusGuard accounts;

    @MockitoBean
    SecondaryLockMenuResolver menus;

    @MockitoBean
    SecondaryLockGuard locks;

    @MockitoBean
    UserLastActiveStore active;

    @MockitoBean
    RedisUtil redis;

    private SaTokenContext originalContext;

    @BeforeEach
    void setUp() {
        originalContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
    }

    @AfterEach
    void restore() {
        SaManager.setSaTokenContext(originalContext);
    }

    private MockHttpServletRequestBuilder request(String method) {
        return post("/api/mcp")
                .contextPath("/api")
                .servletPath("/mcp")
                .contentType("application/json")
                .accept("application/json", "text/event-stream")
                .header("MCP-Protocol-Version", "2026-07-28")
                .header("Mcp-Method", method)
                .content("""
                    {"jsonrpc":"2.0","id":2,"method":"%s","params":{"_meta":{
                    "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                    "io.modelcontextprotocol/clientCapabilities":{} }%s}}
                    """.formatted(method, "tools/call".equals(method) ? ",\"name\":\"aio_life_skill\"" : ""));
    }

    @Test
    void 技能发现和读取要求每次请求认证且保留来源限制() throws Exception {
        mvc.perform(request("skills/list")).andExpect(status().isUnauthorized());
        mvc.perform(request("server/discover").header("Authorization", "Bearer ak-invalid-test"))
                .andExpect(status().isUnauthorized());
        mvc.perform(request("resources/read").header("Origin", "https://example.org"))
                .andExpect(status().isForbidden());
        var key = new ApiKeyEntity();
        key.setId(9L);
        key.setUserId(42L);
        when(keys.getByApiKey("ak-skill-test")).thenReturn(key);
        mvc.perform(request("skills/list").header("Authorization", "Bearer ak-skill-test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.skills[0].uri").value(ApiSkill.URI));
        doAnswer(call -> {
                    assertEquals(42L, StpUtil.getLoginIdAsLong());
                    assertNull(SecondaryLockSession.currentHash());
                    return null;
                })
                .when(locks)
                .checkTool("aio_life_skill");
        mvc.perform(request("tools/call")
                        .header("Mcp-Name", "aio_life_skill")
                        .header("Authorization", "Bearer ak-skill-test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false));
        mvc.perform(request("skills/get")).andExpect(status().isUnauthorized());
    }
}
