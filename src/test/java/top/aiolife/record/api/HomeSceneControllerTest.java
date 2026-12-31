package top.aiolife.record.api;

import cn.dev33.satoken.spring.SaTokenContextRegister;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import top.aiolife.config.CorsConfig;
import top.aiolife.config.SaTokenConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.sso.service.IApiKeyLogService;
import top.aiolife.sso.service.IApiKeyService;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.service.UserLastActiveStore;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
@ContextConfiguration(classes = HomeSceneControllerTest.App.class)
class HomeSceneControllerTest {
    @Import({
        HomeSceneController.class,
        SaTokenConfig.class,
        CorsConfig.class,
        SaTokenContextRegister.class,
        ApiKeyInterceptor.class,
        SecondaryLockInterceptor.class,
        UserLastActiveInterceptor.class,
        ExceptionHandle.class
    })
    static class App {}

    private static final String ROOT = "/api/assets/home-scenes/";
    private static final String BASE = ROOT + "v4/";
    private static final String IMAGE = BASE + "summer/evening.webp";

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

    @ParameterizedTest
    @ValueSource(strings = {"v1", "v2", "v3", "v4"})
    void image_四季与节日全部时段可匿名读取并与内置图片一致(String version) throws Exception {
        var themes = List.of(
                "spring",
                "summer",
                "autumn",
                "winter",
                "new-year",
                "spring-eve",
                "spring-festival",
                "lantern",
                "valentine",
                "womens-day",
                "qingming",
                "labour",
                "children",
                "dragon-boat",
                "qixi",
                "teachers",
                "mid-autumn",
                "national",
                "double-nine",
                "halloween",
                "solstice",
                "christmas-eve",
                "christmas",
                "year-end");
        var periods = List.of("midnight", "dawn", "morning", "noon", "afternoon", "sunset", "evening", "night");
        for (String theme : themes) {
            for (String period : periods) {
                String path = version + "/" + theme + "/" + period + ".webp";
                byte[] file = new ClassPathResource("home-scenes/" + path).getContentAsByteArray();
                mvc.perform(get(ROOT + path).contextPath("/api"))
                        .andExpect(status().isOk())
                        .andExpect(content().contentType("image/webp"))
                        .andExpect(content().bytes(file))
                        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=31536000")))
                        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("public")))
                        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("immutable")))
                        .andExpect(header().stringValues(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"))
                        .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
            }
        }
        verifyNoInteractions(keys, logs, active, accounts);
    }

    @Test
    void image_跨域读取不依赖身份且条件请求可复用缓存() throws Exception {
        var response = mvc.perform(get(IMAGE)
                        .contextPath("/api")
                        .header(HttpHeaders.ORIGIN, "https://mobile.aiolife.top")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer ak-test"))
                .andExpect(status().isOk())
                .andExpect(header().stringValues(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn()
                .getResponse();
        String tag = response.getHeader(HttpHeaders.ETAG);
        assertNotNull(tag);
        mvc.perform(head(IMAGE).contextPath("/api"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, tag))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, response.getContentAsByteArray().length))
                .andExpect(content().bytes(new byte[0]));
        mvc.perform(get(IMAGE).contextPath("/api").header(HttpHeaders.IF_NONE_MATCH, tag))
                .andExpect(status().isNotModified())
                .andExpect(content().bytes(new byte[0]))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("immutable")));
        mvc.perform(get(BASE + "winter/evening.webp").contextPath("/api").header(HttpHeaders.IF_NONE_MATCH, tag))
                .andExpect(status().isOk());
        mvc.perform(get(ROOT + "v3/summer/evening.webp").contextPath("/api").header(HttpHeaders.IF_NONE_MATCH, tag))
                .andExpect(status().isOk());
        mvc.perform(get(ROOT + "v1/summer/evening.webp").contextPath("/api").header(HttpHeaders.IF_NONE_MATCH, tag))
                .andExpect(status().isOk());
        verifyNoInteractions(keys, logs, active, accounts);
    }

    @Test
    void image_缺图和未知版本不缓存() throws Exception {
        for (String url : List.of(
                BASE + "missing/evening.webp",
                BASE + "summer/missing.webp",
                "/api/assets/home-scenes/v999999/summer/evening.webp")) {
            mvc.perform(get(url).contextPath("/api"))
                    .andExpect(status().isNotFound())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(header().doesNotExist(HttpHeaders.ETAG));
        }
        verifyNoInteractions(keys, logs, active, accounts);
    }

    @Test
    void image_无效凭据不能读取其他资源和登录接口() throws Exception {
        for (String url : List.of(BASE + "summer/private.json", BASE + "summer/sub/evening.webp", "/api/home/cards")) {
            mvc.perform(get(url).contextPath("/api").header(HttpHeaders.AUTHORIZATION, "Bearer ak-test"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().doesNotExist(HttpHeaders.ETAG));
        }
    }
}
