package top.aiolife.core.query;

import cn.dev33.satoken.stp.StpUtil;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.feedback.api.FeedbackAdminController;
import top.aiolife.feedback.api.FeedbackController;
import top.aiolife.feedback.pojo.query.FeedbackAdminQuery;
import top.aiolife.feedback.service.IFeedbackService;
import top.aiolife.record.api.BVideoController;
import top.aiolife.record.api.DeviceController;
import top.aiolife.record.api.ExerciseRecordController;
import top.aiolife.record.api.ExpController;
import top.aiolife.record.api.IncomeController;
import top.aiolife.record.api.LeetcodeController;
import top.aiolife.record.api.MemoController;
import top.aiolife.record.api.MovieController;
import top.aiolife.record.api.ReadRecordController;
import top.aiolife.record.api.SysDictDataAdminController;
import top.aiolife.record.api.SysDictTypeAdminController;
import top.aiolife.record.api.TaskController;
import top.aiolife.record.api.ThoughtController;
import top.aiolife.record.api.TimeRecordController;
import top.aiolife.record.api.UserDictDataAdminController;
import top.aiolife.record.api.UserDictDataController;
import top.aiolife.record.enums.LedgerSort;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.query.ExpenseQuery;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.query.TimeRecordQuery;
import top.aiolife.record.pojo.vo.TimeRecordListVO;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.sso.api.AuthController;
import top.aiolife.sso.api.UserCenterController;
import top.aiolife.sso.service.IUserService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QueryHttpContractTest {

    private final JsonMapper mapper = JsonConfig.apiMapper();

    private MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new QueryParamsArgumentResolver(mapper),
                        new top.aiolife.core.web.CurrentUserIdArgumentResolver(),
                        new top.aiolife.core.web.CurrentTokenArgumentResolver())
                .setControllerAdvice(new ExceptionHandle())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(mapper))
                .build();
    }

    static Stream<Arguments> readEndpoints() {
        return Stream.of(
                Arguments.of(DeviceController.class, "/device/query"),
                Arguments.of(FeedbackController.class, "/feedback/my"),
                Arguments.of(ReadRecordController.class, "/read-record/page"),
                Arguments.of(UserDictDataController.class, "/userDictData/query"),
                Arguments.of(UserDictDataAdminController.class, "/userDictData/admin/query"),
                Arguments.of(SysDictTypeAdminController.class, "/sysDictType/query"),
                Arguments.of(BVideoController.class, "/b-video/query"),
                Arguments.of(MovieController.class, "/movie/page"),
                Arguments.of(ExpController.class, "/expense/query"),
                Arguments.of(ExpController.class, "/expense/statisticsByYear"),
                Arguments.of(ExpController.class, "/expense/statisticsByMonth"),
                Arguments.of(IncomeController.class, "/income/query"),
                Arguments.of(IncomeController.class, "/income/statisticsByYear"),
                Arguments.of(IncomeController.class, "/income/statisticsByMonth"),
                Arguments.of(TaskController.class, "/tasks/watched"),
                Arguments.of(TimeRecordController.class, "/timeRecord/query"),
                Arguments.of(TimeRecordController.class, "/timeRecord/queryByDateRange"),
                Arguments.of(TimeRecordController.class, "/timeRecord/queryByDateRangeForAI"),
                Arguments.of(ThoughtController.class, "/thought/query"),
                Arguments.of(SysDictDataAdminController.class, "/sysDictData/query"),
                Arguments.of(ExerciseRecordController.class, "/exerciseRecord/query"),
                Arguments.of(ExerciseRecordController.class, "/exerciseRecord/statistics"),
                Arguments.of(ExerciseRecordController.class, "/exerciseRecord/statistics/light"),
                Arguments.of(ExerciseRecordController.class, "/exerciseRecord/statistics/summary"),
                Arguments.of(MemoController.class, "/memo/query"),
                Arguments.of(UserCenterController.class, "/user-center/list"));
    }

    @ParameterizedTest
    @MethodSource("readEndpoints")
    void testReadEndpoint_接受GET并拒绝旧POST(Class<?> type, String path) throws Exception {
        Object controller = mock(type);
        MockMvc mvc = mvc(controller);
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(controller);
        var getRequest = get(path);
        if (path.equals("/timeRecord/query")) {
            getRequest.param("date", "2026-10-04");
        }
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc.perform(getRequest).andExpect(status().isOk());
        }
        assertEquals(1, mockingDetails(controller).getInvocations().size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void 管理员反馈分页保留平铺筛选条件() throws Exception {
        var service = mock(IFeedbackService.class);
        mvc(new FeedbackAdminController(service))
                .perform(get("/feedback/admin/list")
                        .param("page", "3")
                        .param("pageSize", "20")
                        .param("status", "PENDING")
                        .param("feedbackType", "BUG")
                        .param("keyword", "同步")
                        .param("userId", "123")
                        .param("startTime", "2026-01-01 00:00:00")
                        .param("endTime", "2026-02-01 00:00:00"))
                .andExpect(status().isOk());
        ArgumentCaptor<CommonQuery<FeedbackAdminQuery>> captor = ArgumentCaptor.forClass(CommonQuery.class);
        verify(service).listAdmin(captor.capture());
        var query = captor.getValue();
        assertEquals(3, query.getPage());
        assertEquals(20, query.getPageSize());
        var filters = query.getCondition();
        assertEquals("PENDING", filters.getStatus());
        assertEquals("BUG", filters.getFeedbackType());
        assertEquals("同步", filters.getKeyword());
        assertEquals(123L, filters.getUserId());
        assertEquals("2026-01-01 00:00:00", filters.getStartTime());
        assertEquals("2026-02-01 00:00:00", filters.getEndTime());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testFeedback_状态和类型从平铺URL绑定到泛型DTO() throws Exception {
        FeedbackController controller = mock(FeedbackController.class);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc(controller)
                    .perform(get("/feedback/my")
                            .param("page", "3")
                            .param("pageSize", "20")
                            .param("status", "PENDING")
                            .param("feedbackType", "BUG"))
                    .andExpect(status().isOk());
        }
        ArgumentCaptor<CommonQuery<FeedbackAdminQuery>> captor = ArgumentCaptor.forClass(CommonQuery.class);
        verify(controller).listMy(eq("1"), captor.capture());
        assertEquals(3, captor.getValue().getPage());
        assertEquals(20, captor.getValue().getPageSize());
        assertEquals("PENDING", captor.getValue().getCondition().getStatus());
        assertEquals("BUG", captor.getValue().getCondition().getFeedbackType());
    }

    @Test
    void 运动汇总拒绝错误游标和页大小() throws Exception {
        var controller = mock(ExerciseRecordController.class);
        var http = mvc(controller);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            for (var invalid : List.of("lastDate=2026-02-30", "lastDate=", "pageSize=0", "pageSize=31", "limit=7")) {
                http.perform(get("/exerciseRecord/dashboardSummary?" + invalid)).andExpect(status().isBadRequest());
            }
            verifyNoInteractions(controller);
            http.perform(get("/exerciseRecord/dashboardSummary")).andExpect(status().isOk());
            verify(controller).getDashboardSummary(eq("1"), argThat(query -> query.getPageSize() == 7));
        }
    }

    @ParameterizedTest
    @EnumSource(LedgerSort.class)
    @SuppressWarnings("unchecked")
    void testExpense_分页日期和排序从URL绑定到泛型DTO(LedgerSort sort) throws Exception {
        ExpController controller = mock(ExpController.class);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc(controller)
                    .perform(get("/expense/query")
                            .param("page", "2")
                            .param("pageSize", "20")
                            .param("expenseTypeId", "9007199254740993")
                            .param("startTime", "2026-09-01 08:30:00")
                            .param("endTime", "2026-09-12 23:59:59")
                            .param("endTimeBefore", "2026-09-13 00:00:00")
                            .param("sort", sort.name())
                            .param("remark", "午餐 & 饮料+甜点")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"page\":99,\"condition\":{\"remark\":\"不应读取请求体\"}}"))
                    .andExpect(status().isOk());
        }
        ArgumentCaptor<CommonQuery<ExpenseQuery>> captor = ArgumentCaptor.forClass(CommonQuery.class);
        verify(controller).query(eq("1"), captor.capture());
        CommonQuery<ExpenseQuery> query = captor.getValue();
        assertEquals(2, query.getPage());
        assertEquals(20, query.getPageSize());
        assertEquals("9007199254740993", query.getCondition().getExpenseTypeId());
        assertEquals(LocalDateTime.of(2026, 9, 1, 8, 30), query.getCondition().getStartTime());
        assertEquals("午餐 & 饮料+甜点", query.getCondition().getRemark());
        assertEquals(LocalDateTime.of(2026, 9, 13, 0, 0), query.getCondition().getEndTimeBefore());
        assertEquals(sort, query.getCondition().getSort());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testTimeRecord_仅绑定单日日期不再分页() throws Exception {
        TimeRecordController controller = mock(TimeRecordController.class);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc(controller)
                    .perform(get("/timeRecord/query").param("date", "2026-09-12"))
                    .andExpect(status().isOk());
        }
        ArgumentCaptor<TimeRecordQuery> captor = ArgumentCaptor.forClass(TimeRecordQuery.class);
        verify(controller).query(eq("1"), captor.capture());
        assertEquals(LocalDate.of(2026, 9, 12), captor.getValue().getDate());
        assertFalse(Arrays.stream(captor.getValue().getClass().getDeclaredFields())
                .anyMatch(field -> field.getName().equals("categoryId")));
    }

    @Test
    void testTimeRecord_完整数组返回且日期必填() throws Exception {
        var service = mock(ITimeRecordService.class);
        var controller = new TimeRecordController(service);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc(controller)
                    .perform(get("/timeRecord/query"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("date 不能为空"));
            mvc(controller)
                    .perform(get("/timeRecord/query").param("date", ""))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("date 不能为空"));
            mvc(controller)
                    .perform(get("/timeRecord/query").param("date", "invalid"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(service);
            var date = LocalDate.of(2026, 10, 4);
            var row = new TimeRecordListVO();
            row.setId("9223372036854775807");
            row.setCategoryId(9223372036854775806L);
            row.setDate(date);
            when(service.queryDay(1L, date)).thenReturn(Collections.nCopies(151, row));
            mvc(controller)
                    .perform(get("/timeRecord/query").param("date", date.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(151))
                    .andExpect(jsonPath("$.data[0].categoryId").value("9223372036854775806"))
                    .andExpect(jsonPath("$.data[0].date").value("2026-10-04"));
        }
    }

    @Test
    void testMovie_支持枚举数组单个枚举和布尔条件() throws Exception {
        for (String[] codes : new String[][] {{"in_progress"}, {"in_progress", "on_hold"}}) {
            MovieController controller = mock(MovieController.class);
            mvc(controller)
                    .perform(get("/movie/page").param("statuses", codes).param("page", "3"))
                    .andExpect(status().isOk());
            ArgumentCaptor<MovieQuery> captor = ArgumentCaptor.forClass(MovieQuery.class);
            verify(controller).pageList(captor.capture());
            assertEquals(codes.length, captor.getValue().getStatuses().size());
            assertEquals(
                    ProgressStatusEnum.IN_PROGRESS,
                    captor.getValue().getStatuses().getFirst());
            assertEquals(3, captor.getValue().getPage());
        }
    }

    @Test
    void testInvalidQuery_非法日期和枚举返回400且不调用业务() throws Exception {
        ExpController expense = mock(ExpController.class);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc(expense)
                    .perform(get("/expense/query").param("startTime", "not-a-date"))
                    .andExpect(status().isBadRequest());
            mvc(expense).perform(get("/expense/query").param("sort", "1")).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(expense);
        MovieController movie = mock(MovieController.class);
        mvc(movie).perform(get("/movie/page").param("statuses", "unknown")).andExpect(status().isBadRequest());
        verifyNoInteractions(movie);
    }

    @Test
    void testVerificationCode_仅POST请求体发送且忽略客户端提供的转发头() throws Exception {
        IUserService service = mock(IUserService.class);
        MockMvc mvc = mvc(new AuthController(service));
        for (String path : List.of("/auth/sendEmailCode", "/auth/sendResetPasswordCode")) {
            mvc.perform(get(path).param("email", "user@example.com"))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(header().string("Allow", "POST"));
        }
        verifyNoInteractions(service);
        mvc.perform(post("/auth/sendEmailCode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-forwarded-for", "192.0.2.1")
                        .header("Proxy-Client-IP", "192.0.2.2")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.10");
                            return request;
                        })
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(service).sendRegisterCode("user@example.com", "198.51.100.10");
        mvc.perform(post("/auth/sendResetPasswordCode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-forwarded-for", "192.0.2.2")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.20");
                            return request;
                        })
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isOk());
        verify(service).sendResetPasswordCode("user@example.com", "198.51.100.20");
        verifyNoMoreInteractions(service);
    }

    @Test
    void testVerificationCode_缺少邮箱不发送() throws Exception {
        IUserService service = mock(IUserService.class);
        mvc(new AuthController(service))
                .perform(post("/auth/sendEmailCode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void testNotification_力扣已移除每日一题发送入口() throws Exception {
        var controller = mock(LeetcodeController.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(get("/leetcode/notifyTodayQuestion")).andExpect(status().isNotFound());
        mvc.perform(post("/leetcode/notifyTodayQuestion")).andExpect(status().isNotFound());
        verifyNoInteractions(controller);
    }
}
