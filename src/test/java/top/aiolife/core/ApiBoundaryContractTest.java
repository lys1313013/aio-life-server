package top.aiolife.core;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.api.CbtiController;
import top.aiolife.record.api.MovieController;
import top.aiolife.record.api.ReadRecordController;
import top.aiolife.record.api.TaskController;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.pojo.entity.CbtiPersonalityEntity;
import top.aiolife.record.pojo.entity.CbtiResultEntity;
import top.aiolife.record.pojo.entity.ExpenseEntity;
import top.aiolife.record.pojo.entity.IncomeEntity;
import top.aiolife.record.pojo.entity.TaskEntity;
import top.aiolife.record.pojo.entity.ThoughtEntity;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.query.ReadRecordQuery;
import top.aiolife.record.pojo.req.HonorRecordUpdateReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.pojo.req.ThoughtUpdateReq;
import top.aiolife.record.pojo.req.TimeTrackerCategoryUpdateReq;
import top.aiolife.record.pojo.vo.MovieVO;
import top.aiolife.record.pojo.vo.ReadRecordVO;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.record.service.IDoubanMovieImportService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.ITaskService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 验证真实 HTTP 边界及所有 Controller 的类型，不连接外部服务。 */
class ApiBoundaryContractTest {
    private final JsonMapper json = JsonConfig.apiMapper();

    @BeforeAll
    static void tables() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "api-boundary"), TaskEntity.class);
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "api-boundary-cbti"), CbtiResultEntity.class);
    }

    @Test
    void 所有业务接口出入参及嵌套对象不使用数据库实体() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        int count = 0;
        for (var definition : scanner.findCandidateComponents("top.aiolife")) {
            Class<?> controller = Class.forName(definition.getBeanClassName());
            for (Method method : controller.getDeclaredMethods()) {
                if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    continue;
                }
                count++;
                inspect(
                        method.getGenericReturnType(),
                        new HashSet<>(),
                        controller.getSimpleName() + "." + method.getName());
                for (Type parameter : method.getGenericParameterTypes()) {
                    inspect(parameter, new HashSet<>(), controller.getSimpleName() + "." + method.getName());
                }
            }
        }
        assertTrue(count > 200, "应扫描全部业务接口");
    }

    private void inspect(Type type, Set<Type> visited, String source) {
        if (!visited.add(type)) {
            return;
        }
        if (type instanceof ParameterizedType generic) {
            inspect(generic.getRawType(), visited, source);
            for (Type argument : generic.getActualTypeArguments()) {
                inspect(argument, visited, source);
            }
            return;
        }
        if (!(type instanceof Class<?> cls) || !cls.getName().startsWith("top.aiolife.") || cls.isEnum()) {
            return;
        }
        assertFalse(cls.getPackageName().contains(".pojo.entity"), source + " 暴露持久化对象 " + cls.getName());
        for (Field field : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                inspect(field.getGenericType(), visited, source + "." + field.getName());
            }
        }
        if (cls.getGenericSuperclass() != null) {
            inspect(cls.getGenericSuperclass(), visited, source);
        }
    }

    @Test
    void HTTP更新忽略所属用户审计逻辑删除及只读字段() throws Exception {
        var service = mock(ITaskService.class);
        var controller = new TaskController(service);
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new top.aiolife.core.web.CurrentUserIdArgumentResolver())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(json))
                .build();
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("11");
            mvc.perform(put("/tasks/9007199254740993")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                    {"id":"2","userId":"22","createUser":"22","createTime":"2000-01-01 00:00:00",
                     "isDeleted":1,"completedAt":"2000-01-01 00:00:00","title":"允许修改的内容",
                     "priority":0,"isStarred":0,"status":0,"steps":[],"version":0}
                    """))
                    .andExpect(status().isOk());
            var saved = ArgumentCaptor.forClass(TaskUpdateReq.class);
            verify(service).update(eq(11L), eq(9007199254740993L), saved.capture());
            assertEquals("允许修改的内容", saved.getValue().getTitle());
            JsonNode dto = json.valueToTree(saved.getValue());
            for (String field :
                    List.of("id", "userId", "createUser", "createTime", "isDeleted", "completedAt", "updateUser")) {
                assertFalse(dto.has(field), field);
            }
        }
    }

    @Test
    void HTTP新增返回业务字段且大ID为字符串() throws Exception {
        var service = mock(ITaskService.class);
        var task = new TaskVO();
        task.setId(9007199254740993L);
        task.setProjectId(9007199254740995L);
        task.setCreateTime(LocalDateTime.of(2026, 12, 19, 10, 0));
        when(service.create(eq(11L), any())).thenReturn(task);
        var mvc = MockMvcBuilders.standaloneSetup(new TaskController(service))
                .setCustomArgumentResolvers(new top.aiolife.core.web.CurrentUserIdArgumentResolver())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(json))
                .build();
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("11");
            JsonNode response = json.readTree(mvc.perform(post("/tasks")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                            {"title":"测试任务","projectId":"9007199254740995","userId":"22","id":"3",
                             "priority":0,"isStarred":0,"status":0,"steps":[]}
                            """))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsByteArray());
            verify(service).create(eq(11L), argThat(req -> task.getProjectId().equals(req.getProjectId())));
            assertEquals(0, response.path("code").intValue());
            JsonNode data = response.path("data");
            assertEquals("9007199254740993", data.path("id").asString());
            assertTrue(data.path("id").isString());
            assertEquals("9007199254740995", data.path("projectId").asString());
            assertTrue(data.path("projectId").isString());
            assertEquals("2026-12-19 10:00:00", data.path("createTime").asString());
            for (String field : List.of("userId", "createUser", "updateUser", "updateTime", "isDeleted")) {
                assertFalse(data.has(field), field);
            }
        }
    }

    @Test
    void 闪念备注省略时保留且可显式清空() throws Exception {
        assertNull(RecordApiConvertor.INSTANCE
                .fromThoughtUpdateReq(json.readValue("{}", ThoughtUpdateReq.class))
                .getRemark());
        assertEquals(
                "",
                RecordApiConvertor.INSTANCE
                        .fromThoughtUpdateReq(json.readValue("{\"remark\":null}", ThoughtUpdateReq.class))
                        .getRemark());
    }

    @Test
    void 附件保留空列表及未传的区别() throws Exception {
        assertNull(RecordApiConvertor.INSTANCE
                .fromHonorRecordUpdateReq(json.readValue("{}", HonorRecordUpdateReq.class))
                .getFileIds());
        assertEquals(
                List.of(),
                RecordApiConvertor.INSTANCE
                        .fromHonorRecordUpdateReq(json.readValue("{\"fileIds\":[]}", HonorRecordUpdateReq.class))
                        .getFileIds());
    }

    @Test
    void 分类父级未传和显式null不混淆且隐藏状态为业务字段() throws Exception {
        var absent = RecordApiConvertor.INSTANCE.fromTimeTrackerCategoryUpdateReq(
                json.readValue("{}", TimeTrackerCategoryUpdateReq.class));
        var clear = RecordApiConvertor.INSTANCE.fromTimeTrackerCategoryUpdateReq(
                json.readValue("{\"parentId\":null}", TimeTrackerCategoryUpdateReq.class));
        assertFalse(absent.isParentIdSpecified());
        assertTrue(clear.isParentIdSpecified());
        assertNull(clear.getParentId());
        var hidden = new TimeTrackerCategoryEntity();
        hidden.setIsDeleted(1);
        hidden.setUserId(11L);
        JsonNode result = json.valueToTree(RecordApiConvertor.INSTANCE.toTimeTrackerCategoryVO(hidden));
        assertTrue(result.path("isHidden").asBoolean());
        assertFalse(result.path("preset").asBoolean());
        assertFalse(result.has("userId"));
        hidden.setUserId(null);
        assertTrue(json.valueToTree(RecordApiConvertor.INSTANCE.toTimeTrackerCategoryVO(hidden))
                .path("preset")
                .asBoolean());
        assertFalse(result.has("isDeleted"));
    }

    @Test
    void 前端正在展示的财务时间和闪念时间继续返回() {
        LocalDateTime time = LocalDateTime.of(2026, 10, 1, 12, 30);
        var expense = new ExpenseEntity();
        expense.setCreateTime(time);
        expense.setUpdateTime(time);
        JsonNode expenseJson = json.valueToTree(RecordApiConvertor.INSTANCE.toExpenseVO(expense));
        assertEquals("2026-10-01 12:30:00", expenseJson.path("createTime").asString());
        assertEquals("2026-10-01 12:30:00", expenseJson.path("updateTime").asString());
        var income = new IncomeEntity();
        income.setUpdateTime(time);
        assertEquals(
                "2026-10-01 12:30:00",
                json.valueToTree(RecordApiConvertor.INSTANCE.toIncomeVO(income))
                        .path("updateTime")
                        .asString());
        var thought = new ThoughtEntity();
        thought.setCreateTime(time);
        assertEquals(
                "2026-10-01 12:30:00",
                json.valueToTree(RecordApiConvertor.INSTANCE.toThoughtRecordVO(thought))
                        .path("createTime")
                        .asString());
    }

    @Test
    void 观影与阅读分页只返回记录和总数() {
        var movies = mock(IMovieService.class);
        var movie = new MovieVO();
        movie.setId("9007199254740993");
        var moviePage = new Page<MovieVO>(2, 20, 41);
        moviePage.setRecords(List.of(movie));
        when(movies.pageList(any())).thenReturn(moviePage);
        var movieController = new MovieController(movies, mock(IDoubanMovieImportService.class));
        JsonNode result =
                json.valueToTree(movieController.pageList(new MovieQuery()).getData());
        assertEquals(2, result.size());
        assertEquals("9007199254740993", result.path("items").get(0).path("id").asString());
        assertTrue(result.path("total").isIntegralNumber());
        assertEquals(41, result.path("total").intValue());
        var reads = mock(IReadRecordService.class);
        var readPage = new Page<ReadRecordVO>(1, 20, 0);
        readPage.setRecords(List.of());
        when(reads.pageList(any())).thenReturn(readPage);
        var readController = new ReadRecordController(reads);
        result = json.valueToTree(readController.pageList(new ReadRecordQuery()).getData());
        assertEquals(2, result.size());
        assertEquals(0, result.path("items").size());
        assertTrue(result.path("total").isIntegralNumber());
        assertEquals(0, result.path("total").intValue());
    }

    @Test
    void 动态人格结果不透传持久化对象和内部归属() {
        var personalityMapper = mock(top.aiolife.record.mapper.ICbtiPersonalityMapper.class);
        var resultMapper = mock(top.aiolife.record.mapper.ICbtiResultMapper.class);
        var personality = new CbtiPersonalityEntity();
        personality.setId(1L);
        personality.setCode("fixture");
        personality.setCreateTime(LocalDateTime.now());
        personality.setIsDeleted(0);
        when(personalityMapper.selectOne(any())).thenReturn(personality);
        var stored = new CbtiResultEntity();
        stored.setId(1L);
        stored.setUserId(11L);
        stored.setIsDeleted(0);
        stored.setPersonalityCode("fixture");
        when(resultMapper.selectList(any())).thenReturn(List.of(stored));
        when(resultMapper.selectById(1L)).thenReturn(stored);
        var service = new top.aiolife.record.service.impl.CbtiServiceImpl(
                personalityMapper,
                resultMapper,
                mock(top.aiolife.record.mapper.IAttachmentMapper.class),
                mock(top.aiolife.record.service.VideoCoverStorage.class),
                json,
                mock(top.aiolife.core.util.MinioUtil.class),
                new top.aiolife.config.CbtiConfig());
        var controller = new CbtiController(service);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("11");
            JsonNode list = json.valueToTree(controller.results("11").getData());
            assertFalse(list.get(0).has("imageObject"));
            assertFalse(list.get(0).has("imageUrl"));
            JsonNode result =
                    json.valueToTree(controller.resultDetail("11", "1").getData());
            assertFalse(result.has("userId"));
            assertEquals("fixture", result.path("personality").path("code").asString());
            assertFalse(result.path("personality").has("createTime"));
            assertFalse(result.path("personality").has("isDeleted"));
            assertFalse(result.path("personality").has("imageObject"));
        }
    }
}
