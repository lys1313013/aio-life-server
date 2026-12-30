package top.aiolife.record.api;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.validation.Validation;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.record.pojo.req.ExerciseRecordCreateReq;
import top.aiolife.record.pojo.req.ExerciseRecordUpdateReq;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskProjectCreateReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.service.DeviceExpenseService;
import top.aiolife.record.service.IDeviceService;
import top.aiolife.record.service.IExerciseRecordService;
import top.aiolife.record.service.IExpenseService;
import top.aiolife.record.service.IIncomeService;
import top.aiolife.record.service.ITaskService;
import top.aiolife.record.service.ITimeRecordService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 通过真实控制器、JSON 配置和 Bean Validation 验证请求边界；持久化层用 mock 隔离。 */
class RecordRequestValidationHttpTest {
    private final IDeviceService devices = mock(IDeviceService.class);
    private final DeviceExpenseService deviceExpenses = mock(DeviceExpenseService.class);
    private final IExpenseService expenses = mock(IExpenseService.class);
    private final IIncomeService incomes = mock(IIncomeService.class);
    private final IExerciseRecordService exercises = mock(IExerciseRecordService.class);
    private final ITimeRecordService timeRecords = mock(ITimeRecordService.class);
    private final JsonMapper json = JsonConfig.apiMapper();
    private MockMvc mvc;
    private ITaskService taskService;
    private MockedStatic<StpUtil> stpUtil;

    @BeforeEach
    void setup() {
        taskService = mock(ITaskService.class);
        stpUtil = mockStatic(StpUtil.class);
        stpUtil.when(StpUtil::getLoginIdAsString).thenReturn("7");
        stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
        mvc = MockMvcBuilders.standaloneSetup(
                        new DeviceController(devices, deviceExpenses),
                        new ExpController(expenses, deviceExpenses),
                        new IncomeController(incomes),
                        new TaskController(taskService),
                        new ExerciseRecordController(exercises),
                        new TimeRecordController(timeRecords))
                .setCustomArgumentResolvers(
                        new top.aiolife.core.web.CurrentUserIdArgumentResolver(),
                        new top.aiolife.core.web.CurrentTokenArgumentResolver())
                .setControllerAdvice(new ExceptionHandle())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(json))
                .build();
    }

    @AfterEach
    void tearDown() {
        if (stpUtil != null) {
            stpUtil.close();
        }
    }

    @Test
    void 支出日期必填且时刻可空但不能把无效时刻当零点() throws Exception {
        String fields = """
                "bookkeepingAmount":12.34,"expenseTypeId":"1","payTypeId":"2"
                """;
        String valid = "{" + fields + ",\"expenseDate\":\"2026-12-21\"}";
        for (String bad : List.of(
                "",
                ",\"expenseDate\":null",
                ",\"expenseDate\":\"2026-02-30\"",
                ",\"expenseDate\":\"2026-12-21\",\"expenseTime\":\"24:00:00\"",
                ",\"expenseDate\":\"2026-12-21\",\"expenseTime\":\"2026-12-21 08:00:00\"")) {
            String invalid = "{" + fields + bad + "}";
            for (var request : List.of(
                    post("/expense").content(invalid),
                    post("/expense/saveBatch").content("[" + valid + "," + invalid + "]"))) {
                mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
            }
        }
        verifyNoInteractions(deviceExpenses);
        mvc.perform(post("/expense").contentType(MediaType.APPLICATION_JSON).content(valid))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(post("/expense/saveBatch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                [%s,{%s,"expenseDate":"2026-12-21","expenseTime":"00:00:00"}]
                """.formatted(valid, fields)))
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void 收支超精度金额在写入前拒绝且批量整批拒绝() throws Exception {
        String expense = """
                {"bookkeepingAmount":12.34,"expenseTypeId":"1","payTypeId":"2","expenseDate":"2026-12-21","expenseTime":"12:00:00"}
                """;
        String invalid = expense.replace("12.34", "1.005");
        for (var request : List.of(
                post("/expense").content(invalid),
                post("/expense/saveBatch").content("[" + expense + "," + invalid + "]"),
                put("/expense").content("{\"id\":\"3\",\"transactionAmount\":\"1.005\"}"),
                post("/income").content("{\"grossAmount\":1.005,\"incomeDate\":\"2026-12-21\",\"incomeTypeId\":\"4\"}"),
                put("/income/5").content("{\"taxAmount\":1.005}"))) {
            mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        }
        verifyNoInteractions(expenses, deviceExpenses, incomes);
    }

    @Test
    void testCreate_缺少必填字段不能进入持久化层() throws Exception {
        for (String path : List.of("/tasks", "/tasks/projects", "/exerciseRecord")) {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        }
        verifyNoInteractions(taskService, exercises);
    }

    @Test
    void 设备排序区分来源和目标错误并允许未固定及长整型字符串() throws Exception {
        mvc.perform(put("/device/order")
                        .locale(Locale.US)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                {"id":"-1","targetId":"2","after":false,"isPinned":0}
                """))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL))
                .andExpect(jsonPath("$.message").value("要移动的记录无效，请刷新列表后重试"));
        mvc.perform(put("/device/order")
                        .locale(Locale.US)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                {"id":"1","targetId":"-2","after":false,"isPinned":0}
                """))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL))
                .andExpect(jsonPath("$.message").value("目标记录无效，请刷新列表后重试"));
        verifyNoInteractions(devices);
        mvc.perform(put("/device/order").contentType(MediaType.APPLICATION_JSON).content("""
                {"id":"9007199254740993","targetId":"2","after":false,"isPinned":0}
                """))
                .andExpect(jsonPath("$.code").value(0));
        verify(devices).move(7L, new ItemMoveReq(9007199254740993L, 2L, false, 0));
    }

    @Test
    void 英文环境下默认校验提示保留数值边界且不展示正则表达式() throws Exception {
        mvc.perform(post("/device")
                        .locale(Locale.US)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                {"name":"设备","purchasePrice":-1}
                """))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL))
                .andExpect(jsonPath("$.message").value("数值必须大于或等于 0"));
        mvc.perform(post("/device")
                        .locale(Locale.US)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                {"name":"设备","fileId":"invalid"}
                """))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL))
                .andExpect(jsonPath("$.message").value("输入格式不正确"));
        verifyNoInteractions(devices);
    }

    @Test
    void 设备名称为空或空白时提示具体字段() throws Exception {
        for (var request : List.of(post("/device"), put("/device/1"))) {
            mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"   \"}"))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL))
                    .andExpect(jsonPath("$.message").value("请输入设备名称"));
        }
        mvc.perform(post("/device").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL))
                .andExpect(jsonPath("$.message").value("请输入设备名称"));
        verifyNoInteractions(devices);
    }

    @Test
    void testExercise_负数量在新增更新和时迹内嵌请求都被拒绝() throws Exception {
        mvc.perform(
                        post("/exerciseRecord")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"exerciseTypeId\":\"9007199254740993\",\"exerciseDate\":\"2026-10-22\",\"exerciseCount\":-5}"))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        mvc.perform(put("/exerciseRecord/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exerciseCount\":-5}"))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        for (var request : List.of(post("/timeRecord"), put("/timeRecord/1"))) {
            mvc.perform(request.contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exercises\":[{\"exerciseTypeId\":\"1\",\"exerciseCount\":-5}]}"))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        }
        verifyNoInteractions(exercises, timeRecords);
    }

    @Test
    void 时迹日期起止分钟与运动日期类型次数不能显式置空() throws Exception {
        for (String field : List.of("startMinute", "endMinute", "date")) {
            mvc.perform(put("/timeRecord/1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"" + field + "\":null}"))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        }
        for (String field : List.of("exerciseTypeId", "exerciseCount", "exerciseDate")) {
            mvc.perform(put("/exerciseRecord/1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"" + field + "\":null}"))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        }
        verifyNoInteractions(timeRecords, exercises);
    }

    @Test
    void 时迹新增和编辑都拒绝空明细及缺少类型的明细() throws Exception {
        for (String item : List.of(
                "null",
                "{\"id\":\"9007199254740993\",\"exerciseCount\":12}",
                "{\"exerciseTypeId\":\"7\",\"exerciseCount\":null}")) {
            for (var request : List.of(post("/timeRecord"), put("/timeRecord/1"))) {
                mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content("""
                        {"startMinute":10,"endMinute":20,"exercises":[%s]}
                        """.formatted(item)))
                        .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
            }
        }
        verifyNoInteractions(timeRecords);
    }

    @Test
    void 任务与项目共用封面目录且拒绝任意地址() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (var type : List.of(TaskCreateReq.class, TaskProjectCreateReq.class)) {
                assertTrue(validator.validateValue(type, "coverKey", null).isEmpty());
                for (String key : List.of(
                        "design",
                        "reading",
                        "camping",
                        "cycling",
                        "zen",
                        "photography",
                        "gradient-polar",
                        "solid-lilac")) {
                    assertTrue(validator.validateValue(type, "coverKey", key).isEmpty(), key);
                }
                for (String key : List.of("", "unlisted", "solid-red", "https://example.com/a.svg")) {
                    assertEquals(
                            1, validator.validateValue(type, "coverKey", key).size(), key);
                }
            }
        }
    }

    @Test
    void testTaskDates_区分本地日期和严格空格日期时间() throws Exception {
        mvc.perform(put("/tasks/9007199254740993")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"任务","priority":0,"status":1,"isStarred":1,"version":0,"steps":[],
                                 "dueDate":"2026-10-23","plannedDate":"2026-10-22",
                                 "startTime":"2026-10-22 10:30:00","endTime":"2026-10-22 11:30:00"}
                                """))
                .andExpect(jsonPath("$.code").value(0));
        var task = ArgumentCaptor.forClass(TaskUpdateReq.class);
        verify(taskService).update(eq(7L), eq(9007199254740993L), task.capture());
        assertEquals(LocalDate.of(2026, 10, 23), task.getValue().getDueDate());
        assertEquals(LocalDate.of(2026, 10, 22), task.getValue().getPlannedDate());
        assertEquals(LocalDateTime.of(2026, 10, 22, 10, 30), task.getValue().getStartTime());
        assertEquals(LocalDateTime.of(2026, 10, 22, 11, 30), task.getValue().getEndTime());
    }

    @Test
    void testMalformedInput_无效日期和类型以及缺少参数返回统一参数错误() throws Exception {
        String task = """
                {"title":"任务","priority":0,"status":1,"isStarred":1,"version":0,"steps":[],%s}
                """;
        for (String field : List.of(
                "{",
                "\"startTime\":\"2026-02-30 10:30:00\"",
                "\"startTime\":\"2026-10-22T10:30:00\"",
                "\"startTime\":\"2026-10-22T10:30:00Z\"",
                "\"startTime\":123",
                "\"dueDate\":\"2026-10-22 10:30:00\"")) {
            mvc.perform(put("/tasks/1").contentType(MediaType.APPLICATION_JSON).content(task.formatted(field)))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        }
        mvc.perform(get("/tasks/undefined")).andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        mvc.perform(put("/tasks/1/state")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":1}"))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        verifyNoInteractions(taskService);
    }

    @Test
    void testUpdate_保留可选字段与日期空值且拒绝空白标题和非法状态() throws Exception {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(new ExerciseRecordUpdateReq()).isEmpty());
            var update = json.readValue("""
                    {"title":"任务","status":1,"priority":0,"isStarred":0,"steps":[],"version":0,
                     "startTime":null,"endTime":null}
                    """, TaskUpdateReq.class);
            assertTrue(validator.validate(update).isEmpty());
            assertNull(update.getStartTime());
            assertNull(update.getEndTime());
        }
        mvc.perform(put("/tasks/1").contentType(MediaType.APPLICATION_JSON).content("""
                        {"title":" ","status":1,"priority":0,"isStarred":0,"steps":[],"version":0}
                        """))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        mvc.perform(put("/tasks/1/state")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"stepId\":\"1\",\"isCompleted\":2}"))
                .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        verifyNoInteractions(taskService);
    }

    @Test
    void testCreate_合法必填字段和零数量可通过且创建日期采用同一格式() throws Exception {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var exercise = json.readValue(
                    "{\"exerciseTypeId\":\"9007199254740993\",\"exerciseDate\":\"2026-10-22\",\"exerciseCount\":0}",
                    ExerciseRecordCreateReq.class);
            assertTrue(validator.validate(exercise).isEmpty());
            exercise.setExerciseCount(null);
            assertTrue(validator.validate(exercise).isEmpty());

            var task = json.readValue("""
                    {"title":"任务","status":0,"priority":0,"isStarred":0,"dueDate":"2026-10-22",
                     "steps":[{"title":"明细","isCompleted":0}]}
                    """, TaskCreateReq.class);
            assertTrue(validator.validate(task).isEmpty());
            assertNull(task.getProjectId());
            assertEquals(LocalDate.of(2026, 10, 22), task.getDueDate());
            assertEquals(0, task.getSteps().getFirst().getIsCompleted());
        }
    }

    @Test
    void testSteps_步骤列表元素字段约束必须生效() throws Exception {
        String body = """
                {"title":"任务","priority":0,"status":0,"isStarred":0,"steps":%s}
                """;
        for (String steps : List.of("[{}]", "[null]", "null", "[{\"title\":\"\",\"isCompleted\":0}]")) {
            mvc.perform(post("/tasks").contentType(MediaType.APPLICATION_JSON).content(body.formatted(steps)))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.PARAM_FAIL));
        }
        verifyNoInteractions(taskService);
    }
}
