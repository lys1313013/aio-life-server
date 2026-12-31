package top.aiolife.config;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.spring.SaTokenContextRegister;
import cn.dev33.satoken.stp.StpUtil;
import io.swagger.v3.core.util.PathUtils;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.configuration.SpringDocJavadocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.docs.api.DocumentationController;
import top.aiolife.docs.mcp.ApiOperationRegistry;
import top.aiolife.docs.service.ApiSkill;
import top.aiolife.docs.service.DocumentationService;
import top.aiolife.sso.api.BrowserExtensionAuthController;
import top.aiolife.sso.api.QrLoginController;
import top.aiolife.sso.api.WechatAuthController;
import top.aiolife.sso.api.WechatWebLoginController;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.service.IApiKeyService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Answers.RETURNS_DEFAULTS;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 真实 Controller + springdoc + 认证拦截器；仅模拟业务依赖，不连接数据库、Redis 等外部服务。 */
@WebMvcTest(properties = "springdoc.api-docs.enabled=true")
@ContextConfiguration(classes = OpenApiIntegrationTest.DocumentationApplication.class)
@ImportAutoConfiguration({
    SpringDocConfiguration.class,
    SpringDocConfigProperties.class,
    SpringDocJavadocConfiguration.class,
    SpringDocWebMvcConfiguration.class,
    MultipleOpenApiSupportConfiguration.class
})
class OpenApiIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper mapper;

    @Autowired
    RequestMappingHandlerMapping mappings;

    @Autowired
    IApiKeyService apiKeyService;

    private MockedStatic<StpUtil> login;
    private SaTokenContext previousContext;

    @BeforeEach
    void authenticated() {
        previousContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        login = mockStatic(StpUtil.class);
        login.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
    }

    @AfterEach
    void closeLogin() {
        login.close();
        SaManager.setSaTokenContext(previousContext);
    }

    @Test
    void 动态JSON响应不暴露Jackson内部属性() throws Exception {
        JsonNode schema = document("/v3/api-docs").at("/components/schemas/JsonNode");
        assertEquals("object", schema.path("type").asString());
        assertFalse(schema.has("properties"), schema.toString());
    }

    @Test
    void 局部更新区分可省略与可空并保留嵌套约束() throws Exception {
        JsonNode full = document("/v3/api-docs");
        JsonNode detail = discovery("/docs/operations/put_timeRecord_id").path("definition");
        for (var api : List.of(full, document("/v3/api-docs/record"), detail)) {
            JsonNode update = api.at("/components/schemas/TimeRecordUpdateReq");
            assertTrue(update.at("/properties/exercises/nullable").asBoolean());
            assertFalse(update.path("required").toString().contains("exercises"));
            assertTrue(update.at("/properties/startMinute").isObject());
            assertFalse(update.at("/properties/startMinute/nullable").asBoolean());
            assertFalse(update.path("required").toString().contains("startMinute"));
            JsonNode exercise = resolve(api, update.at("/properties/exercises/items"));
            assertTrue(exercise.path("required").toString().contains("exerciseTypeId"));
            assertFalse(exercise.at("/properties/exerciseTypeId/nullable").asBoolean());
            assertTrue(exercise.at("/properties/description/nullable").asBoolean());
        }
        JsonNode schemas = full.at("/components/schemas");
        assertTrue(schemas.at("/ExpenseCreateReq/required").toString().contains("expenseDate"));
        assertFalse(schemas.at("/ExpenseCreateReq/required").toString().contains("expenseTime"));
        assertFalse(
                schemas.at("/ExpenseUpdateReq/properties/expenseDate/nullable").asBoolean());
        assertTrue(
                schemas.at("/ExpenseUpdateReq/properties/expenseTime/nullable").asBoolean());
        assertEquals(
                "HH:mm:ss",
                schemas.at("/ExpenseUpdateReq/properties/expenseTime/x-date-format")
                        .asString());
        assertEquals(
                "10:30:00",
                schemas.at("/ExpenseVO/properties/expenseTime/example").asString());
        assertTrue(schemas.at("/DeviceUpdateReq/properties/endDate/nullable").asBoolean());
        assertFalse(schemas.at("/DeviceUpdateReq/properties/rating/nullable").asBoolean());
        assertTrue(schemas.at("/SystemConfigUpdateReq/required").toString().contains("configValue"));
        assertTrue(schemas.at("/SystemConfigUpdateReq/properties/configValue/nullable")
                .asBoolean());
        JsonNode admin = schemas.path("UserUpdateReq");
        assertTrue(admin.at("/properties/introduction/nullable").asBoolean());
        assertTrue(admin.at("/properties/nickname").isObject());
        assertFalse(admin.at("/properties/nickname/nullable").asBoolean());
        assertFalse(admin.path("required").toString().contains("nickname"));
        schemas.forEach(schema -> assertFalse(schema.path("properties").has("providedFields")));
    }

    @Test
    void 快捷导航与通知偏好引用各自的明细类型() throws Exception {
        JsonNode api = document("/v3/api-docs");
        JsonNode quickNav = resolve(api, api.at("/components/schemas/QuickNavSaveReq/properties/items/items"));
        JsonNode preference =
                resolve(api, api.at("/components/schemas/NotificationPreferenceUpdateReq/properties/items/items"));
        assertTrue(quickNav.path("properties").has("menuId"));
        assertFalse(quickNav.path("properties").has("channel"));
        assertTrue(preference.path("properties").has("channel"));
        assertFalse(preference.path("properties").has("menuId"));
    }

    @Test
    void LLM接口已移除且MCP接口保留() throws Exception {
        JsonNode document = document("/v3/api-docs");
        JsonNode paths = document.path("paths");
        paths.propertyNames().forEach(path -> assertFalse(path.startsWith("/llm/"), path));
        assertTrue(paths.path("/mcp/tools/call").has("post"));
        mappings.getHandlerMethods().keySet().forEach(mapping -> {
            mapping.getPatternValues().forEach(path -> assertFalse(path.startsWith("/llm/"), path));
        });
    }

    @Test
    void 通用工具覆盖所有文档操作且限制有说明(@Autowired ApiOperationRegistry registry) throws Exception {
        var result = mvc.perform(get("/api/v3/api-docs").contextPath("/api"))
                .andExpect(status().isOk())
                .andReturn();
        var inventory = registry.inventory(result.getRequest());
        var ids = new HashSet<String>();
        mapper.readTree(result.getResponse().getContentAsByteArray())
                .path("paths")
                .forEach(path -> path.forEach(
                        operation -> ids.add(operation.path("operationId").asString())));
        Files.createDirectories(Path.of("target/openapi"));
        Files.writeString(
                Path.of("target/openapi/mcp-coverage.json"),
                mapper.writerWithDefaultPrettyPrinter().writeValueAsString(inventory));
        assertTrue(ids.size() > 200);
        assertEquals(
                ids,
                inventory.stream()
                        .map(ApiOperationRegistry.Summary::operationId)
                        .collect(java.util.stream.Collectors.toSet()));
        for (var item : inventory) {
            assertNotEquals("未唯一匹配业务路由", item.restriction(), item.operationId());
            assertNotEquals("暂不支持此请求或响应类型", item.restriction(), item.operationId());
            if (item.tool() == null) {
                assertNotNull(item.restriction(), item.operationId());
            } else {
                assertEquals("GET".equals(item.method()) ? "api_query" : "api_write", item.tool(), item.operationId());
            }
        }
    }

    @Test
    void 文档覆盖所有已加载业务路由且操作标识唯一() throws Exception {
        JsonNode document = document("/v3/api-docs");
        Files.createDirectories(Path.of("target/openapi"));
        Files.writeString(Path.of("target/openapi/openapi.json"), document.toPrettyString());
        assertEquals("3.0.1", document.path("openapi").asString());
        assertEquals(
                "/api", document.path("servers").get(0).path("url").asString().replace("http://localhost", ""));
        var ids = new HashSet<String>();
        var templates = new HashSet<String>();
        document.path("paths")
                .propertyNames()
                .forEach(path -> assertTrue(templates.add(path.replaceAll("\\{[^}]+}", "{}")), "重复路径模板 " + path));
        document.path("paths")
                .forEach(path -> path.forEach(operation ->
                        assertTrue(ids.add(operation.path("operationId").asString()), "operationId 必须唯一")));
        validateReferences(document, document);
        assertTrue(ids.size() > 200, "必须扫描真实业务 Controller");
        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("top.aiolife.")
                    || handler.hasMethodAnnotation(Hidden.class)
                    || handler.getBeanType().isAnnotationPresent(Hidden.class)) {
                return;
            }
            for (String path : mapping.getPatternValues()) {
                // springdoc 会去掉 Spring 的 catch-all 路径变量前缀 *。
                String documentedPath = PathUtils.parsePath(path.replace("{*", "{"), new LinkedHashMap<>());
                assertTrue(document.path("paths").has(documentedPath), "缺少路由 " + path);
                mapping.getMethodsCondition()
                        .getMethods()
                        .forEach(method -> assertTrue(
                                document.path("paths")
                                        .path(documentedPath)
                                        .has(method.name().toLowerCase(Locale.ROOT)),
                                "缺少操作 " + method + " " + path));
            }
        });
    }

    @Test
    void 文档包含真实泛型响应字符串ID枚举日期格式和JavaDoc() throws Exception {
        JsonNode document = document("/v3/api-docs");
        JsonNode goal =
                document.path("components").path("schemas").path("GoalVO").path("properties");
        assertEquals("string", goal.path("id").path("type").asString());
        assertFalse(goal.has("userId"));
        assertFalse(goal.has("isDeleted"));
        assertTrue(goal.path("title").path("description").asString().contains("目标标题"));
        assertTrue(goal.path("status").path("enum").toString().contains("in_progress"));
        assertEquals(
                "2026-09-29 10:30:00", goal.path("startDate").path("example").asString());
        assertFalse(goal.path("startDate").has("format"));
        assertEquals(
                "yyyy-MM-dd HH:mm:ss",
                goal.path("startDate").path("x-date-format").asString());
        JsonNode response = resolve(document, document.at("/paths/~1goals/get/responses/200/content/*~1*/schema"));
        if (response.isMissingNode()) {
            response =
                    resolve(document, document.at("/paths/~1goals/get/responses/200/content/application~1json/schema"));
        }
        assertEquals(
                "#/components/schemas/GoalVO",
                response.at("/properties/data/items/$ref").asString());
        JsonNode pages = document.path("components").path("schemas");
        int pageCount = 0;
        for (var entry : pages.properties()) {
            JsonNode properties = entry.getValue().path("properties");
            if (properties.has("items") && properties.has("total")) {
                assertEquals("integer", properties.at("/total/type").asString());
                // 搭配列表始终返回 int 总数，通用分页等使用可空的 Long 计数。
                boolean outfitPage = entry.getKey().equals("WardrobeOutfitPageVO");
                assertEquals(
                        outfitPage ? "int32" : "int64",
                        properties.at("/total/format").asString(),
                        entry.getKey());
                assertEquals(!outfitPage, properties.at("/total/nullable").asBoolean(false), entry.getKey());
                assertFalse(properties.path("total").has("pattern"));
                pageCount++;
            }
        }
        assertTrue(pageCount > 5, "必须覆盖多个业务泛型分页响应");
        assertEquals("integer", response.at("/properties/code/type").asString());
        assertEquals("int32", response.at("/properties/code/format").asString());
        assertTrue(response.at("/properties/code/example").isIntegralNumber());
        assertEquals(0, response.at("/properties/code/example").intValue());
        assertTrue(response.at("/properties/message/description").asString().contains("提示信息"));
        assertFalse(response.path("properties").has("rscode"));
        assertFalse(response.path("properties").has("result"));
        assertEquals(
                "binary",
                document.at("/paths/~1file~1download~1{id}/get/responses/200/content/*~1*/schema/format")
                        .asString());
    }

    @Test
    void 业务数量字段和衣柜分类季节映射描述为整数() throws Exception {
        JsonNode schemas = document("/v3/api-docs").path("components").path("schemas");
        Map<String, List<String>> fields = Map.of(
                "BankCardCoverTemplateVO", List.of("usageCount"),
                "MembershipStatsVO",
                        List.of(
                                "activeCount",
                                "expiringCount",
                                "renewingCount",
                                "expiredCount",
                                "expiringThisMonthCount",
                                "renewingThisMonthCount"),
                "WardrobeStatsVO", List.of("totalCount"));
        fields.forEach((name, counts) -> counts.forEach(count -> {
            JsonNode schema = schemas.path(name).path("properties").path(count);
            assertEquals("integer", schema.path("type").asString(), name + "." + count);
            assertEquals("int32", schema.path("format").asString());
        }));
        for (String name : List.of("categoryCount", "seasonCount")) {
            JsonNode values = schemas.path("WardrobeStatsVO")
                    .path("properties")
                    .path(name)
                    .path("additionalProperties");
            assertEquals("integer", values.path("type").asString());
            assertEquals("int32", values.path("format").asString());
        }
    }

    @Test
    void 查询参数平铺且数组采用重复键不生成GET请求体() throws Exception {
        JsonNode document = document("/v3/api-docs");
        JsonNode range = document.at("/paths/~1timeRecord~1queryByDateRange/get");
        Map<String, JsonNode> parameters = parameters(range);
        assertTrue(
                parameters.keySet().containsAll(List.of("page", "pageSize", "startDate", "endDate")),
                parameters.keySet().toString());
        assertFalse(parameters.keySet().stream().anyMatch(name -> name.startsWith("condition")));
        assertFalse(range.has("requestBody"));
        JsonNode statuses =
                parameters(document.at("/paths/~1read-record~1page/get")).get("statuses");
        assertNotNull(statuses);
        assertEquals("form", statuses.path("style").asString());
        assertTrue(statuses.path("explode").asBoolean());
        assertTrue(statuses.at("/schema/items/enum").toString().contains("on_hold"));
    }

    @Test
    void 分页只展示统一名称() throws Exception {
        JsonNode document = document("/v3/api-docs");
        for (String path : List.of(
                "/movie/page",
                "/read-record/page",
                "/tasks",
                "/message/page",
                "/message/admin/list",
                "/system/bank-card-covers/page",
                "/github/recent-commits")) {
            Map<String, JsonNode> query =
                    parameters(document.path("paths").path(path).path("get"));
            assertTrue(query.containsKey("page"), path + " 缺少 page");
            assertTrue(query.containsKey("pageSize"), path + " 缺少 pageSize");
            for (String alias : List.of("current", "size", "get", "perPage")) {
                assertFalse(query.containsKey(alias), path + ": " + alias);
            }
        }
        Map<String, JsonNode> cursor =
                parameters(document.path("paths").path("/weread/recent").path("get"));
        assertTrue(cursor.containsKey("cursor"));
        assertTrue(cursor.containsKey("pageSize"));
        assertFalse(cursor.containsKey("size"));
        assertFalse(cursor.containsKey("page"));
    }

    @Test
    void 分组文档及YAML可读取并保留认证要求() throws Exception {
        JsonNode record = document("/v3/api-docs/record");
        assertTrue(record.path("paths").has("/goals"));
        assertFalse(record.path("paths").has("/auth/login"));
        assertEquals(
                "bearer",
                record.at("/components/securitySchemes/bearerAuth/scheme").asString());
        assertTrue(record.path("security").get(0).has("bearerAuth"));
        JsonNode sso = document("/v3/api-docs/sso");
        assertTrue(sso.at("/paths/~1auth~1login/post/security").isArray());
        assertTrue(sso.at("/paths/~1auth~1login/post/security").isEmpty());
        String yaml = mvc.perform(get("/api/v3/api-docs.yaml").contextPath("/api"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(yaml.contains("openapi: 3.0.1"));
        String groupYaml = mvc.perform(get("/api/v3/api-docs.yaml/record").contextPath("/api"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(groupYaml.contains("/goals:"));
        assertFalse(groupYaml.contains("/auth/login:"));
        for (String group :
                List.of("system", "wardrobe", "membership", "bankcard", "feedback", "relationship", "mcp")) {
            JsonNode groupDocument = document("/v3/api-docs/" + group);
            assertTrue(groupDocument.has("openapi"));
            assertFalse(groupDocument.path("paths").has("/goals"));
            validateReferences(groupDocument, groupDocument);
        }
    }

    @Test
    void 未登录可读取全部和分组文档但业务接口仍需鉴权() throws Exception {
        login.when(StpUtil::getLoginIdAsLong).thenThrow(new NotLoginException("未登录", "test", null));
        for (String path : List.of("/v3/api-docs", "/v3/api-docs.yaml")) {
            mvc.perform(get("/api" + path).contextPath("/api")).andExpect(status().isOk());
            for (String group : List.of(
                    "record",
                    "sso",
                    "system",
                    "wardrobe",
                    "membership",
                    "bankcard",
                    "feedback",
                    "relationship",
                    "mcp")) {
                mvc.perform(get("/api" + path + "/" + group).contextPath("/api"))
                        .andExpect(status().isOk());
            }
        }
        login.verify(StpUtil::getLoginIdAsLong, never());
        for (String path : List.of(
                "/goals", "/timeRecord/queryByDateRange", "/v3/api-docs-private", "/v3/api-docs.yaml-private")) {
            mvc.perform(get("/api" + path).contextPath("/api"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401))
                    .andExpect(jsonPath("$.message").value("登录已过期，请重新登录"))
                    .andExpect(jsonPath("$.rscode").doesNotExist())
                    .andExpect(jsonPath("$.result").doesNotExist());
        }
    }

    @Test
    void 读取公开文档不校验附带的APIKey() throws Exception {
        login.when(StpUtil::getLoginIdAsLong).thenThrow(new NotLoginException("未登录", "test", null));
        var result = mvc.perform(get("/api/v3/api-docs/record")
                        .contextPath("/api")
                        .header("Authorization", "Bearer ak-invalid-document-test"))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(mapper.readTree(result.getResponse().getContentAsByteArray()).has("openapi"));
        login.verify(StpUtil::getLoginIdAsLong, never());
        verify(apiKeyService, never()).getByApiKey(anyString());
    }

    @Test
    void 匿名读取原始Skill且仅放行指定文件() throws Exception {
        login.when(StpUtil::getLoginIdAsLong).thenThrow(new NotLoginException("未登录", "test", null));
        byte[] skill = new ClassPathResource("skills/aio-life-api/SKILL.md").getContentAsByteArray();
        mvc.perform(get("/api/docs/skills/aio-life-api/SKILL.md").contextPath("/api"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/markdown;charset=UTF-8"))
                .andExpect(content().bytes(skill));
        login.verify(StpUtil::getLoginIdAsLong, never());
        for (String path : List.of("/docs/skills/other/SKILL.md", "/docs/skills/aio-life-api/other.md")) {
            mvc.perform(get("/api" + path).contextPath("/api")).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void 渐进文档匿名可读且目录数量与模块搜索一致() throws Exception {
        login.when(StpUtil::getLoginIdAsLong).thenThrow(new NotLoginException("未登录", "test", null));
        JsonNode catalog = discovery("/docs/catalog");
        assertTrue(catalog.path("operationCount").asInt() > 200);
        var modules = new HashSet<String>();
        catalog.path("modules").forEach(module -> modules.add(module.path("id").asString()));
        assertTrue(modules.containsAll(List.of(
                "record", "sso", "system", "wardrobe", "membership", "bankcard", "feedback", "relationship", "mcp")));
        for (JsonNode module : catalog.path("modules")) {
            JsonNode page =
                    discovery("/docs/operations?module=" + module.path("id").asString());
            assertEquals(
                    module.path("operationCount").asInt(), page.path("total").asInt());
            assertFalse(module.path("name").asString().isBlank());
            for (JsonNode item : page.path("items")) {
                assertTrue(item.path("modules")
                        .toString()
                        .contains(module.path("id").asString()));
                assertFalse(item.has("definition"));
            }
        }
        mvc.perform(get("/api/docs/operations/get_goals")
                        .contextPath("/api")
                        .header("Authorization", "Bearer ak-invalid-document-test"))
                .andExpect(status().isOk());
        login.verify(StpUtil::getLoginIdAsLong, never());
        verify(apiKeyService, never()).getByApiKey(anyString());
        for (String path : List.of("/docs/private", "/docs/catalog-private", "/docs/operations-private", "/goals")) {
            mvc.perform(get("/api" + path).contextPath("/api")).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void 搜索支持中文模块分页并校验边界() throws Exception {
        JsonNode goals = discovery("/docs/operations?keyword=目标&module=record&pageSize=100");
        assertTrue(goals.path("total").isIntegralNumber(), "分页总数必须返回 JSON 整数");
        assertTrue(goals.path("items").toString().contains("get_goals"));
        assertEquals(
                1,
                discovery("/docs/operations?keyword=get_goals&pageSize=1")
                        .path("items")
                        .size());
        JsonNode first = discovery("/docs/operations?page=1&pageSize=2");
        JsonNode second = discovery("/docs/operations?page=2&pageSize=2");
        assertEquals(2, first.path("items").size());
        assertEquals(first.path("total"), second.path("total"));
        assertTrue(first.at("/items/1/operationId")
                        .asString()
                        .compareTo(second.at("/items/0/operationId").asString())
                < 0);
        assertTrue(discovery("/docs/operations?page=2147483647&pageSize=100")
                .path("items")
                .isEmpty());
        assertEquals(
                0,
                discovery("/docs/operations?keyword=no-such-operation-xyz")
                        .path("total")
                        .asInt());
        for (String query : List.of(
                "page=0",
                "page=-1",
                "page=abc",
                "page=2147483648",
                "pageSize=0",
                "pageSize=101",
                "pageSize=1.5",
                "module=missing",
                "keyword=" + "a".repeat(201))) {
            mvc.perform(get("/api/docs/operations?" + query).contextPath("/api"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/docs/operations/missing_operation").contextPath("/api"))
                .andExpect(status().isNotFound());
    }

    @Test
    void 中文字典搜索覆盖用户及系统字典操作() throws Exception {
        JsonNode results = discovery("/docs/operations?keyword=字典&pageSize=100");
        Map<String, JsonNode> found = new LinkedHashMap<>();
        results.path("items").forEach(item -> found.put(item.path("operationId").asString(), item));
        JsonNode api = document("/v3/api-docs");
        int dictionaryCount = 0;
        for (var path : api.path("paths").properties()) {
            if (List.of("/userDictData/", "/userDictType/", "/sysDictData/", "/sysDictType/").stream()
                    .noneMatch(prefix -> (path.getKey() + "/").startsWith(prefix))) {
                continue;
            }
            for (var method : path.getValue().properties()) {
                String id = method.getValue().path("operationId").asString();
                assertTrue(found.containsKey(id), "中文搜索遗漏字典接口：" + id);
                assertTrue(found.get(id).path("name").asString().contains("字典"), id);
                dictionaryCount++;
            }
        }
        assertTrue(dictionaryCount > 0);
        assertTrue(found.containsKey("get_userDictData_id"), "应可发现业务关联 ID 的名称解析接口");
    }

    @Test
    void 所有公开操作都有简短中文名称且常用业务可搜索() throws Exception {
        JsonNode api = document("/v3/api-docs");
        api.path("paths")
                .properties()
                .forEach(path -> path.getValue().properties().forEach(method -> {
                    String summary = method.getValue().path("summary").asString();
                    String location = method.getKey() + " " + path.getKey();
                    assertTrue(summary.matches(".*[\\p{IsHan}].*"), "缺少中文名称：" + location);
                    assertTrue(summary.length() <= 32, "名称应简短：" + location);
                    assertFalse(List.of("新增", "删除", "更新", "查询列表", "拖拽排序").contains(summary), location);
                }));
        for (var entry : Map.ofEntries(
                        Map.entry("收入", "get_income_query"),
                        Map.entry("支出", "get_expense_query"),
                        Map.entry("财务", "get_home_sections_finance_calendar"),
                        Map.entry("收支", "get_home_sections_finance_calendar"),
                        Map.entry("银行卡", "get_bank_cards"),
                        Map.entry("会员", "get_membership_list"),
                        Map.entry("微信读书", "get_weread_recent"),
                        Map.entry("纪念日", "get_anniversaryRecords"),
                        Map.entry("运动", "get_exerciseRecord_query"),
                        Map.entry("设备", "get_device_query"),
                        Map.entry("导出", "get_me_data_exports_catalog"),
                        Map.entry("采集", "get_capture_options"),
                        Map.entry("定时任务", "get_system_scheduled_jobs"),
                        Map.entry("授权", "post_query_access_token"))
                .entrySet()) {
            assertTrue(
                    discovery("/docs/operations?keyword=" + entry.getKey() + "&pageSize=100")
                            .path("items")
                            .toString()
                            .contains(entry.getValue()),
                    entry.toString());
        }
        assertFalse(api.path("paths").has("/internal/query/access/evaluate"));
        assertFalse(api.path("paths").has("/internal/query/access/check-token"));
    }

    @Test
    void 财务日历和阅读统计的周期模型互不混用() throws Exception {
        JsonNode api = document("/v3/api-docs");
        var bucketRefs = new HashSet<String>();
        for (String schemaName : List.of("FinanceCalendarVO", "FinanceOverviewCalendarVO", "WereadStatsVO")) {
            JsonNode bucketRef = api.path("components")
                    .path("schemas")
                    .path(schemaName)
                    .path("properties")
                    .path("buckets")
                    .path("items");
            assertTrue(bucketRefs.add(bucketRef.path("$ref").asString()), "同名周期模型不能相互覆盖");
            JsonNode fields = resolve(api, bucketRef).path("properties");
            if (schemaName.equals("WereadStatsVO")) {
                assertTrue(fields.has("seconds"));
                assertFalse(fields.has("amount"));
            } else {
                for (String field : List.of("amount", "startDate", "endDate", "future")) {
                    assertTrue(fields.has(field), schemaName + " 缺少 " + field);
                }
                assertFalse(fields.has("seconds"));
                if (schemaName.equals("FinanceOverviewCalendarVO")) {
                    for (String field : List.of("income", "expense", "balance")) {
                        assertTrue(fields.has(field));
                    }
                }
            }
        }
        for (String path : List.of(
                "/home/sections/expense/calendar",
                "/home/sections/income/calendar",
                "/home/sections/finance/calendar")) {
            Map<String, JsonNode> query =
                    parameters(api.path("paths").path(path).path("get"));
            assertTrue(query.get("date").path("description").asString().contains("yyyy-MM"), path);
            assertTrue(query.get("granularity").path("description").asString().contains("week"), path);
        }
    }

    @Test
    void 匿名入口列表不可替换元素且扫码确认和账号绑定仍需登录() throws Exception {
        for (var paths : List.of(
                BrowserExtensionAuthController.PUBLIC_PATHS,
                QrLoginController.PUBLIC_PATHS,
                WechatAuthController.PUBLIC_PATHS,
                WechatWebLoginController.PUBLIC_PATHS)) {
            assertThrows(UnsupportedOperationException.class, () -> paths.set(0, paths.getFirst()));
        }

        var api = document("/v3/api-docs").path("paths");
        for (String path : List.of(
                "/auth/qr-login", "/auth/qr-login/{id}/status", "/auth/wechat/mini/login", "/auth/wechat/web/create")) {
            var security = api.path(path)
                    .path(path.endsWith("/status") ? "get" : "post")
                    .path("security");
            assertTrue(security.isArray() && security.isEmpty(), path);
        }
        for (String path : List.of(
                "/auth/qr-login/decision",
                "/auth/wechat/mini/bind",
                "/auth/wechat/web/confirm",
                "/auth/browser-extension/authorize")) {
            var operation = api.path(path).path("post");
            assertFalse(operation.isMissingNode(), path);
            assertFalse(operation.has("security"), path);
        }
    }

    @Test
    void 匿名图片及协议文档不要求凭据而相邻业务仍需鉴权() throws Exception {
        JsonNode api = document("/v3/api-docs");
        for (String path : List.of(
                "/auth/legal",
                "/f/{id}.{extension}",
                "/membership/provider-icons/{key}",
                "/assets/home-scenes/{version}/{theme}/{period}.webp")) {
            JsonNode security = api.path("paths").path(path).path("get").path("security");
            assertTrue(security.isArray() && security.isEmpty(), path);
        }
        assertFalse(api.path("paths").has("/cbti/images/{objectName}"));
        JsonNode cbtiImageUpload =
                api.path("paths").path("/cbti/admin/personalities/{code}/image").path("post");
        assertFalse(cbtiImageUpload.isMissingNode());
        assertFalse(cbtiImageUpload.path("security").isArray());
        for (String path : List.of("/membership/provider-icons", "/membership/providers", "/auth/info")) {
            assertFalse(
                    api.path("paths").path(path).path("get").path("security").isArray(), path);
        }
        assertTrue(api.at("/security/0").has("bearerAuth"));
    }

    @Test
    void 认证上下文参数不出现在完整分组及单接口文档中() throws Exception {
        JsonNode full = document("/v3/api-docs");
        JsonNode record = document("/v3/api-docs/record");
        JsonNode goalDetail = discovery("/docs/operations/get_goals").path("definition");
        JsonNode refreshDetail =
                discovery("/docs/operations/post_goals_progress_refresh").path("definition");

        for (JsonNode api : List.of(full, record, goalDetail)) {
            JsonNode goals = api.at("/paths/~1goals/get");
            assertEquals(
                    Set.of("type", "status", "keyword", "isPinned"),
                    parameters(goals).keySet());
        }
        for (JsonNode api : List.of(full, record, refreshDetail)) {
            JsonNode refresh = api.at("/paths/~1goals~1progress~1refresh/post");
            assertTrue(parameters(refresh).isEmpty());
            assertTrue(refresh.path("requestBody").path("required").asBoolean());
            assertTrue(api.at("/security/0").has("bearerAuth"));
        }

        JsonNode audit = full.at("/paths/~1system~1data-export-audits/get");
        assertEquals(Set.of("page", "pageSize", "userId"), parameters(audit).keySet());
    }

    @Test
    void 单接口文档引用完整保留鉴权且不污染原始文档() throws Exception {
        JsonNode original = document("/v3/api-docs");
        JsonNode detail = discovery("/docs/operations/get_goals");
        JsonNode definition = detail.path("definition");
        assertEquals("GET", detail.path("method").asString());
        assertEquals("/goals", detail.path("path").asString());
        assertEquals(1, definition.path("paths").size());
        assertEquals(1, definition.path("paths").path("/goals").size());
        assertEquals("/api", definition.at("/servers/0/url").asString());
        assertEquals(original.at("/paths/~1goals/get"), definition.at("/paths/~1goals/get"));
        assertTrue(definition.at("/security/0").has("bearerAuth"));
        assertTrue(definition.at("/components/securitySchemes").has("bearerAuth"));
        assertTrue(definition.at("/components/schemas").size()
                < original.at("/components/schemas").size());
        validateReferences(definition, definition);
        JsonNode anonymous = discovery("/docs/operations/post_auth_login").path("definition");
        assertTrue(anonymous.path("security").isEmpty());
        assertFalse(anonymous.at("/components/securitySchemes").has("bearerAuth"));
        validateReferences(anonymous, anonymous);
        assertEquals(original, document("/v3/api-docs"));
        Files.createDirectories(Path.of("target/openapi"));
        Files.writeString(Path.of("target/openapi/goal-detail.json"), detail.toPrettyString());
    }

    @Test
    void 所有已启用操作均可独立解析引用() throws Exception {
        JsonNode page = discovery("/docs/operations?pageSize=100");
        int total = page.path("total").asInt();
        for (int index = 1; (index - 1) * 100 < total; index++) {
            if (index > 1) {
                page = discovery("/docs/operations?pageSize=100&page=" + index);
            }
            for (JsonNode item : page.path("items")) {
                JsonNode definition = discovery(
                                "/docs/operations/" + item.path("operationId").asString())
                        .path("definition");
                assertEquals(1, definition.path("paths").size());
                validateReferences(definition, definition);
            }
        }
    }

    @Test
    void 常用中文业务词能发现新增和查询且详情契约准确() throws Exception {
        for (var entry : Map.of(
                        "待办", "post_tasks", "闪念", "post_thought", "时迹", "post_timeRecord", "阅读", "get_read_record_page")
                .entrySet()) {
            assertTrue(discovery("/docs/operations?keyword=" + entry.getKey() + "&pageSize=100")
                    .path("items")
                    .toString()
                    .contains(entry.getValue()));
        }
        JsonNode api = document("/v3/api-docs");
        JsonNode goalType = parameters(api.at("/paths/~1goals/get")).get("type").path("schema");
        assertEquals("integer", goalType.path("type").asString());
        assertEquals(10, goalType.path("enum").size());
        assertEquals(6, goalType.path("enum").get(5).asInt());
        assertTrue(goalType.path("description").asString().contains("6=年度目标"));
        for (String path : List.of("/read-record/page", "/movie/page")) {
            JsonNode operation = api.path("paths").path(path).path("get");
            assertFalse(parameters(operation).get("page").path("required").asBoolean());
            assertFalse(parameters(operation).get("pageSize").path("required").asBoolean());
            assertEquals(
                    "array",
                    parameters(operation)
                            .get("statuses")
                            .path("schema")
                            .path("type")
                            .asString());
            for (JsonNode param : operation.path("parameters")) {
                assertFalse(List.of("status", "activeOnly")
                        .contains(param.path("name").asString()));
            }
        }
        JsonNode schemas = api.at("/components/schemas");
        assertTrue(schemas.path("TimeRecordSaveReq").path("required").toString().contains("startMinute"));
        assertTrue(schemas.path("TimeRecordSaveReq").path("required").toString().contains("endMinute"));
        assertFalse(
                schemas.path("TimeRecordUpdateReq").path("required").toString().contains("startMinute"));
        assertEquals(
                1439,
                schemas.at("/TimeRecordSaveReq/properties/endMinute/maximum").asInt());
        assertTrue(schemas.at("/ReadRecordCreateReq/properties/totalProgress/description")
                .asString()
                .contains("单位"));
        assertTrue(schemas.at("/TaskCreateReq/properties/projectId/description")
                .asString()
                .contains("/tasks/projects"));
        assertTrue(
                schemas.path("ReadRecordCreateReq").path("required").toString().contains("title"));
    }

    private JsonNode discovery(String path) throws Exception {
        JsonNode response = document(path);
        assertEquals(0, response.path("code").intValue(), response.toString());
        return response.path("data");
    }

    private JsonNode document(String path) throws Exception {
        return mapper.readTree(mvc.perform(get("/api" + path).contextPath("/api"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    }

    private JsonNode resolve(JsonNode document, JsonNode schema) {
        return schema.has("$ref") ? document.at(schema.path("$ref").asString().substring(1)) : schema;
    }

    private void validateReferences(JsonNode document, JsonNode node) {
        if (node.has("$ref")) {
            String reference = node.path("$ref").asString();
            assertTrue(reference.startsWith("#/"));
            assertFalse(document.at(reference.substring(1)).isMissingNode(), "缺少 Schema " + reference);
        }
        if (node.isContainer()) {
            node.forEach(child -> validateReferences(document, child));
        }
    }

    private Map<String, JsonNode> parameters(JsonNode operation) {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        operation
                .path("parameters")
                .forEach(parameter -> result.put(parameter.path("name").asString(), parameter));
        return result;
    }

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(
            basePackages = "top.aiolife",
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = RestController.class),
            excludeFilters =
                    @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = DocumentationController.class))
    @Import({
        ApiSkill.class,
        ApiOperationRegistry.class,
        DocumentationController.class,
        DocumentationService.class,
        OpenApiConfig.class,
        JsonConfig.class,
        QueryParamsConfig.class,
        ExceptionHandle.class,
        SaTokenConfig.class,
        SaTokenContextRegister.class,
        ApiKeyInterceptor.class,
        SecondaryLockInterceptor.class,
        UserLastActiveInterceptor.class
    })
    static class DocumentationApplication {
        @Bean
        static BeanFactoryPostProcessor controllerDependencies() {
            return factory -> {
                List<Class<?>> dependencies = new ArrayList<>();
                for (String name : factory.getBeanDefinitionNames()) {
                    String className = factory.getBeanDefinition(name).getBeanClassName();
                    if (className == null || !className.startsWith("top.aiolife.")) {
                        continue;
                    }
                    Class<?> type =
                            ClassUtils.resolveClassName(className, OpenApiIntegrationTest.class.getClassLoader());
                    if (!type.isAnnotationPresent(RestController.class)
                            && !List.of(
                                            ApiKeyInterceptor.class,
                                            SecondaryLockInterceptor.class,
                                            UserLastActiveInterceptor.class)
                                    .contains(type)) {
                        continue;
                    }
                    Arrays.stream(type.getDeclaredConstructors())
                            .forEach(constructor -> dependencies.addAll(List.of(constructor.getParameterTypes())));
                    Arrays.stream(type.getDeclaredFields())
                            .filter(field -> field.isAnnotationPresent(Autowired.class))
                            .forEach(field -> dependencies.add(field.getType()));
                }
                for (Class<?> dependency : dependencies) {
                    if (factory.getBeanNamesForType(dependency, true, false).length == 0) {
                        factory.registerSingleton(
                                "documentationMock:" + dependency.getName(), mockDependency(dependency));
                    }
                }
            };
        }

        private static Object mockDependency(Class<?> dependency) {
            if (!Filter.class.isAssignableFrom(dependency)) {
                return mock(dependency);
            }
            // MockMvc 会自动注册 Filter 类型的 Controller 依赖；模拟过滤器必须放行请求链。
            // 保留真实认证拦截器，地图代理过滤器本身由专用 HTTP 测试覆盖。
            return mock(dependency, invocation -> {
                if ("doFilter".equals(invocation.getMethod().getName())) {
                    FilterChain chain = invocation.getArgument(2);
                    chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
                    return null;
                }
                return RETURNS_DEFAULTS.answer(invocation);
            });
        }
    }
}
