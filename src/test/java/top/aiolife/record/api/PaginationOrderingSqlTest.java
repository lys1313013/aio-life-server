package top.aiolife.record.api;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.MybatisXMLMapperBuilder;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.bankcard.service.BankCardDictionaryGuard;
import top.aiolife.config.JsonConfig;
import top.aiolife.config.MybatisPlusConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.query.QueryParamsArgumentResolver;
import top.aiolife.record.mapper.IBVideoMapper;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.mapper.IMemoMapper;
import top.aiolife.record.mapper.ISysDictDataMapper;
import top.aiolife.record.mapper.ISysDictTypeMapper;
import top.aiolife.record.mapper.ITaskMapper;
import top.aiolife.record.mapper.ITaskProjectMapper;
import top.aiolife.record.mapper.ITaskStepMapper;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.service.DeviceExpenseService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.record.service.VideoCoverService;
import top.aiolife.record.service.impl.BVideoServiceImpl;
import top.aiolife.record.service.impl.DeviceServiceImpl;
import top.aiolife.record.service.impl.SysDictServiceImpl;
import top.aiolife.record.service.impl.TaskServiceImpl;
import top.aiolife.record.service.impl.UserDictDataServiceImpl;
import top.aiolife.support.PostgresFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 自建 PostgreSQL 18、生产表结构及分页插件：同排序值跨页不能遗漏/重复记录。 */
@Tag("integration")
class PaginationOrderingSqlTest {
    private static JdbcTemplate jdbc;
    private static SqlSession session;
    private final JsonMapper json = JsonConfig.apiMapper();

    @BeforeAll
    static void 启动数据库() throws Exception {
        var source = PostgresFixture.create();
        jdbc = new JdbcTemplate(source);
        var configuration = new MybatisConfiguration();
        configuration.setEnvironment(new Environment("test", new JdbcTransactionFactory(), source));
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addInterceptor(new MybatisPlusConfig().mybatisPlusInterceptor());
        for (Class<?> mapper : List.of(
                ITaskMapper.class,
                ITaskProjectMapper.class,
                ITaskStepMapper.class,
                IMemoMapper.class,
                IDeviceMapper.class,
                IBVideoMapper.class,
                ISysDictDataMapper.class,
                ISysDictTypeMapper.class)) {
            configuration.addMapper(mapper);
        }
        String videoMapperPath = "mapper/IBVideoMapper.xml";
        try (var mapperFile = Resources.getResourceAsStream(videoMapperPath)) {
            new MybatisXMLMapperBuilder(mapperFile, configuration, videoMapperPath, configuration.getSqlFragments())
                    .parse();
        }
        // 自动提交，避免查询事务的共享锁阻塞清空夹具的 TRUNCATE。
        session = new MybatisSqlSessionFactoryBuilder().build(configuration).openSession(true);
    }

    @AfterAll
    static void 关闭会话() {
        if (session != null) {
            session.close();
        }
    }

    @BeforeEach
    void 插入夹具() {
        for (int id : List.of(5, 3, 1, 4, 2)) {
            jdbc.update(
                    "INSERT INTO task_project(id,user_id,name,icon,color,create_time) VALUES (?,7,'项目','book-open','#336699','2026-10-22 10:00:00')",
                    id);
            jdbc.update(
                    "INSERT INTO task(id,user_id,title,project_id,create_time) VALUES (?,7,'任务',?,'2026-10-22 10:00:00')",
                    id,
                    id % 2 == 0 ? null : id);
            jdbc.update("INSERT INTO memo(id,user_id,title,update_time) VALUES (?,7,'笔记','2026-10-22 10:00:00')", id);
            jdbc.update("INSERT INTO sys_dict_type(id,dict_name,dict_type) VALUES (?,'分类',?)", id, "type-" + id);
            jdbc.update(
                    "INSERT INTO sys_dict_data(id,dict_type_id,sort_order,dict_label,dict_value) VALUES (?,1,0,'字典',?)",
                    id,
                    "value-" + id);
        }
    }

    @AfterEach
    void 清空夹具() {
        // JDBC 重建夹具不会使跨用例共用的 MyBatis 一级缓存失效。
        session.clearCache();
        jdbc.execute("TRUNCATE task, task_step, task_project, memo, sys_dict_type, sys_dict_data, device, b_video");
    }

    private MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new QueryParamsArgumentResolver(json),
                        new top.aiolife.core.web.CurrentUserIdArgumentResolver(),
                        new top.aiolife.core.web.CurrentTokenArgumentResolver())
                .setControllerAdvice(new ExceptionHandle())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(json))
                .build();
    }

    private void assertPages(Object controller, String path, String idField, List<String> expected) throws Exception {
        MockMvc mvc = mvc(controller);
        List<String> ids = new ArrayList<>();
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            login.when(StpUtil::getLoginIdAsString).thenReturn("7");
            for (int page = 1; page <= 4; page++) {
                JsonNode response = json.readTree(mvc.perform(
                                get(path).param("page", Integer.toString(page)).param("pageSize", "2"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.total").value(5))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
                JsonNode items = response.path("data").path("items");
                assertEquals(page <= 2 ? 2 : page == 3 ? 1 : 0, items.size());
                for (JsonNode item : items) {
                    ids.add(item.path(idField).asString());
                }
            }
        }
        assertEquals(expected, ids);
    }

    @Test
    void testTaskAndProject_同一创建时间的独立任务和项目任务按ID稳定跨页() throws Exception {
        var service = new TaskServiceImpl(
                session.getMapper(ITaskMapper.class),
                session.getMapper(ITaskProjectMapper.class),
                session.getMapper(ITaskStepMapper.class));
        var controller = new TaskController(service);
        assertPages(controller, "/tasks", "id", List.of("5", "4", "3", "2", "1"));
        assertPages(controller, "/tasks/projects", "id", List.of("5", "4", "3", "2", "1"));
    }

    @Test
    void testMemo_同更新时间按ID倒序跨页() throws Exception {
        var memoService = new top.aiolife.record.service.impl.MemoServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(
                memoService, "baseMapper", session.getMapper(IMemoMapper.class));
        assertPages(new MemoController(memoService), "/memo/query", "id", List.of("5", "4", "3", "2", "1"));
    }

    @Test
    void 设备统计包含未加载分页并复用列表关键词() throws Exception {
        jdbc.update("""
                INSERT INTO device (id, user_id, name, spec, type, status, remark, purchase_date, end_date,
                                    purchase_price, is_deleted)
                VALUES (21,7,'电脑','机身余量 10%','81','1',NULL,'2026-10-01','2026-10-03',12.30,0),
                       (22,7,'手机',NULL,'82','4','备机',NULL,NULL,20,0),
                       (23,7,'未分类',NULL,NULL,'2',NULL,NULL,NULL,5,0),
                       (24,7,'已删除','10%','81','1',NULL,NULL,NULL,90,1),
                       (25,8,'其他用户','10%','81','1',NULL,NULL,NULL,99,0)
                """);
        var service = new DeviceServiceImpl(mock(RecordImageService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(
                service, "baseMapper", session.getMapper(IDeviceMapper.class));
        var devices = mvc(new DeviceController(service, mock(DeviceExpenseService.class)));
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("7");
            devices.perform(get("/device/query").param("keyword", "%").param("pageSize", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value("21"));
            devices.perform(get("/device/query").param("keyword", "备机").param("type", "82"))
                    .andExpect(jsonPath("$.data.items[0].id").value("22"));
            devices.perform(get("/device/query").param("status", "4").param("pageSize", "1"))
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value("22"));
            devices.perform(get("/device/query").param("status", "4").param("type", "81"))
                    .andExpect(jsonPath("$.data.total").value(0));
            JsonNode result = json.readTree(
                            devices.perform(get("/device/statistics").param("keyword", "%"))
                                    .andExpect(status().isOk())
                                    .andExpect(jsonPath("$.code").value(0))
                                    .andReturn()
                                    .getResponse()
                                    .getContentAsByteArray())
                    .path("data");
            var byType = new HashMap<String, JsonNode>();
            for (JsonNode row : result) {
                byType.put(row.path("type").asString(), row);
            }
            assertEquals(Set.of("", "81", "82"), byType.keySet());
            assertTrue(byType.get("").path("count").isIntegralNumber());
            assertEquals(1, byType.get("").path("count").asInt());
            assertEquals(0, byType.get("82").path("count").asInt());
            assertEquals(1, byType.get("81").path("usingCount").asInt());
            assertEquals(
                    0,
                    new BigDecimal("12.30")
                            .compareTo(
                                    new BigDecimal(byType.get("").path("amount").asString())));
            assertEquals(
                    0,
                    new BigDecimal("6.15")
                            .compareTo(new BigDecimal(
                                    byType.get("").path("dailyCost").asString())));

            JsonNode allResult = json.readTree(devices.perform(get("/device/statistics"))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsByteArray())
                    .path("data");
            byType.clear();
            for (JsonNode row : allResult) {
                byType.put(row.path("type").asString(), row);
            }
            assertEquals(3, byType.get("").path("count").asInt());
            assertEquals(
                    0,
                    new BigDecimal("37.30")
                            .compareTo(
                                    new BigDecimal(byType.get("").path("amount").asString())));
            assertEquals(
                    0,
                    new BigDecimal("6.15")
                            .compareTo(byType.get("").path("dailyCost").decimalValue()));
            assertTrue(byType.get("82").path("dailyCost").isNull());

            login.when(StpUtil::getLoginIdAsString).thenReturn("99");
            devices.perform(get("/device/statistics"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].type").value(""))
                    .andExpect(jsonPath("$.data[0].count").value(0));
        }
    }

    @Test
    void 设备按购买日期和价格筛选后再分页和统计() throws Exception {
        jdbc.update("""
                INSERT INTO device (id, user_id, name, type, purchase_date, purchase_price)
                VALUES (31,7,'测试一','81','2026-10-01',0),
                       (32,7,'测试二','81','2026-10-31',12.30),
                       (33,7,'测试三','82','2026-10-15',12.31),
                       (34,7,'测试四','82','2026-11-01',10),
                       (35,7,'测试五','82',NULL,10),
                       (36,7,'测试六','82','2026-10-20',NULL),
                       (37,7,'其他','82','2026-10-20',8)
                """);
        var service = new DeviceServiceImpl(mock(RecordImageService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(
                service, "baseMapper", session.getMapper(IDeviceMapper.class));
        var devices = mvc(new DeviceController(service, mock(DeviceExpenseService.class)));
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("7");
            var filters = new LinkedMultiValueMap<String, String>();
            filters.add("keyword", "测试");
            filters.add("startDate", "2026-10-01");
            filters.add("endDate", "2026-10-31");
            filters.add("minPrice", "0");
            filters.add("maxPrice", "12.30");
            devices.perform(get("/device/query")
                            .params(filters)
                            .param("pageSize", "1")
                            .param("page", "2"))
                    .andExpect(jsonPath("$.data.total").value(2))
                    .andExpect(jsonPath("$.data.items[0].id").value("31"));
            JsonNode stats = json.readTree(
                            devices.perform(get("/device/statistics").params(filters))
                                    .andExpect(jsonPath("$.code").value(0))
                                    .andReturn()
                                    .getResponse()
                                    .getContentAsByteArray())
                    .path("data");
            var byType = new HashMap<String, JsonNode>();
            for (JsonNode row : stats) {
                byType.put(row.path("type").asString(), row);
            }
            assertEquals(2, byType.get("").get("count").asInt());
            assertEquals(2, byType.get("81").get("count").asInt());
            assertEquals(0, byType.get("82").get("count").asInt());
            assertEquals(
                    0,
                    new BigDecimal("12.30")
                            .compareTo(
                                    new BigDecimal(byType.get("").get("amount").asString())));
            devices.perform(get("/device/query").param("type", "82").param("minPrice", "10"))
                    .andExpect(jsonPath("$.data.total").value(3));
            devices.perform(get("/device/query").param("startDate", "2026-10-31"))
                    .andExpect(jsonPath("$.data.total").value(2));
            devices.perform(get("/device/query").param("maxPrice", "0"))
                    .andExpect(jsonPath("$.data.total").value(1));
            for (String path : List.of("/device/query", "/device/statistics")) {
                devices.perform(get(path).param("startDate", "2026-10-31").param("endDate", "2026-10-01"))
                        .andExpect(jsonPath("$.code").value(100400));
                devices.perform(get(path).param("minPrice", "1").param("maxPrice", "0"))
                        .andExpect(jsonPath("$.code").value(100400));
                for (String invalid : List.of("-1", "0.001", "100000000")) {
                    devices.perform(get(path).param("minPrice", invalid))
                            .andExpect(jsonPath("$.code").value(100400));
                }
            }
        }
    }

    @Test
    void 视频分页按关键词状态和用户筛选() throws Exception {
        jdbc.update("""
                INSERT INTO b_video (id, user_id, title, url, duration_seconds, status, owner_name, notes, is_deleted)
                VALUES (31,7,'课程','https://example.com/31',30,'in_progress','模拟_A',NULL,0),
                       (32,7,'课程','https://example.com/32',30,'in_progress','模拟','保留 _ 标记',0),
                       (33,7,'_已完成','https://example.com/33',30,'completed',NULL,NULL,0),
                       (34,7,'普通记录','https://example.com/34',30,'in_progress',NULL,NULL,0),
                       (35,7,'_已删除','https://example.com/35',30,'in_progress',NULL,NULL,1),
                       (36,8,'_其他账号','https://example.com/36',30,'in_progress',NULL,NULL,0)
                """);
        var service = new BVideoServiceImpl(mock(VideoCoverService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(
                service, "baseMapper", session.getMapper(IBVideoMapper.class));
        var videos = mvc(new BVideoController(service));
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("7");
            videos.perform(get("/b-video/query")
                            .param("keyword", "_")
                            .param("status", "in_progress")
                            .param("pageSize", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.total").value(2))
                    .andExpect(jsonPath("$.data.items.length()").value(1));
            videos.perform(get("/b-video/query").param("keyword", "_").param("status", "completed"))
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value("33"));
        }
    }

    @Test
    void 字典数量按展示值跨类型汇总且仅首屏返回() throws Exception {
        jdbc.update("UPDATE sys_dict_data SET dict_type_id = 2, is_enabled = 0 WHERE id = 2");
        jdbc.update("UPDATE sys_dict_data SET is_deleted = 1 WHERE id = 3");
        jdbc.update("UPDATE sys_dict_data SET dict_label = '其他' WHERE id = 4");
        var service = new SysDictServiceImpl(
                session.getMapper(ISysDictDataMapper.class),
                session.getMapper(ISysDictTypeMapper.class),
                mock(BankCardDictionaryGuard.class));
        var dictionaries = mvc(new SysDictDataAdminController(service));
        var response = dictionaries
                .perform(get("/sysDictData/query")
                        .param("dictLabel", "典")
                        .param("dictType", "type-1")
                        .param("pageSize", "1"))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.typeCounts.length()").value(2))
                .andReturn()
                .getResponse();
        var counts = new HashMap<String, Integer>();
        for (JsonNode row :
                json.readTree(response.getContentAsByteArray()).path("data").path("typeCounts")) {
            assertTrue(row.path("count").isIntegralNumber());
            counts.put(row.path("dictType").asString(), row.path("count").asInt());
        }
        assertEquals(Map.of("type-1", 2, "type-2", 1), counts);
        dictionaries
                .perform(get("/sysDictData/query").param("page", "2").param("pageSize", "1"))
                .andExpect(jsonPath("$.data.typeCounts").doesNotExist());
        dictionaries
                .perform(get("/sysDictData/query").param("dictLabel", "无匹配"))
                .andExpect(jsonPath("$.data.typeCounts.length()").value(0));
    }

    @Test
    void testDictionary_同排序值的字典与类型具有唯一排序() throws Exception {
        var guard = mock(BankCardDictionaryGuard.class);
        var data = session.getMapper(ISysDictDataMapper.class);
        var types = session.getMapper(ISysDictTypeMapper.class);
        var dictService = new SysDictServiceImpl(data, types, guard);
        assertPages(
                new SysDictDataAdminController(dictService),
                "/sysDictData/query",
                "id",
                List.of("1", "2", "3", "4", "5"));
        assertPages(
                new SysDictTypeAdminController(dictService),
                "/sysDictType/query",
                "id",
                List.of("1", "2", "3", "4", "5"));
    }

    @Test
    void testUserDictionary_公共和个人分类同排序值时按ID稳定分页() throws Exception {
        var cache = mock(UserDictDataCache.class);
        List<UserDictDataEntity> entries = new ArrayList<>();
        for (long id : List.of(5L, 3L, 1L, 4L, 2L)) {
            UserDictDataEntity entry = new UserDictDataEntity();
            entry.setId(id);
            entry.setSortOrder(0);
            entry.setIsEnabled(1);
            entries.add(entry);
        }
        when(cache.list(null, null)).thenReturn(entries.subList(0, 3));
        when(cache.list(7L, null)).thenReturn(entries.subList(3, 5));
        var controller =
                new UserDictDataController(new UserDictDataServiceImpl(cache, mock(DistributedLockExecutor.class)));
        assertPages(controller, "/userDictData/query", "id", List.of("1", "2", "3", "4", "5"));
    }

    @Test
    void testUserDictionary_合法超大页码返回空页而不溢出() throws Exception {
        var cache = mock(UserDictDataCache.class);
        UserDictDataEntity item = new UserDictDataEntity();
        item.setId(1L);
        when(cache.list(null, null)).thenReturn(List.of());
        when(cache.list(7L, null)).thenReturn(List.of(item));
        var controller =
                new UserDictDataController(new UserDictDataServiceImpl(cache, mock(DistributedLockExecutor.class)));
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            login.when(StpUtil::getLoginIdAsString).thenReturn("7");
            mvc(controller)
                    .perform(get("/userDictData/query")
                            .param("page", "2147483647")
                            .param("pageSize", "200"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items").isEmpty());
        }
    }
}
