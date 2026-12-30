package top.aiolife.core.query;

import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.bankcard.api.BankCardCoverTemplateAdminController;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.record.api.EventRecordController;
import top.aiolife.record.api.ExerciseRecordController;
import top.aiolife.record.api.GitHubController;
import top.aiolife.record.api.MovieController;
import top.aiolife.record.api.ReadRecordController;
import top.aiolife.record.api.TaskController;
import top.aiolife.record.api.WereadController;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.query.WereadRecentQuery;
import top.aiolife.record.service.EventRecordService;
import top.aiolife.sso.api.MessageAdminController;
import top.aiolife.sso.api.MessageController;
import top.aiolife.wardrobe.api.WardrobeController;
import top.aiolife.wardrobe.enums.WardrobeSort;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaginationHttpContractTest {
    private final JsonMapper mapper = JsonConfig.apiMapper();

    private MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new QueryParamsArgumentResolver(mapper),
                        new top.aiolife.core.web.CurrentUserIdArgumentResolver(),
                        new top.aiolife.core.web.CurrentTokenArgumentResolver())
                .setControllerAdvice(new ExceptionHandle())
                .build();
    }

    static Stream<Arguments> endpoints() {
        return Stream.of(
                Arguments.of(ExerciseRecordController.class, "/exerciseRecord/query", 200),
                Arguments.of(MovieController.class, "/movie/page", 200),
                Arguments.of(GitHubController.class, "/github/recent-commits", 100),
                Arguments.of(ReadRecordController.class, "/read-record/page", 200),
                Arguments.of(TaskController.class, "/tasks", 200),
                Arguments.of(WardrobeController.class, "/wardrobe/items", 200),
                Arguments.of(TaskController.class, "/tasks/projects", 200),
                Arguments.of(MessageController.class, "/message/page", 50),
                Arguments.of(MessageAdminController.class, "/message/admin/list", 200),
                Arguments.of(BankCardCoverTemplateAdminController.class, "/system/bank-card-covers/page", 100));
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void testPagination_非法参数在调用业务前返回400(Class<?> type, String path, int limit) throws Exception {
        Object controller = mock(type);
        MockMvc mvc = mvc(controller);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            for (String invalid : List.of("0", "-1", "abc", "1.5", "2147483648", "")) {
                mvc.perform(get(path).param("page", invalid)).andExpect(status().isBadRequest());
                mvc.perform(get(path).param("pageSize", invalid)).andExpect(status().isBadRequest());
            }
            mvc.perform(get(path).param("pageSize", String.valueOf(limit + 1))).andExpect(status().isBadRequest());
            mvc.perform(get(path).param("page", "1", "2")).andExpect(status().isBadRequest());
            verifyNoInteractions(controller);
            mvc.perform(get(path).param("page", "2").param("pageSize", String.valueOf(limit)))
                    .andExpect(status().isOk());
            assertEquals(1, mockingDetails(controller).getInvocations().size());
        }
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void testPagination_只接受当前参数名(Class<?> type, String path, int limit) throws Exception {
        Object controller = mock(type);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            for (String alias : List.of("current", "size", "get", "perPage")) {
                mvc(controller).perform(get(path).param(alias, "2")).andExpect(status().isBadRequest());
            }
        }
        verifyNoInteractions(controller);
    }

    @Test
    void 衣橱分页绑定多季和排序且拒绝未知值() throws Exception {
        var controller = mock(WardrobeController.class);
        var mvc = mvc(controller);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc.perform(get("/wardrobe/items").param("sort", "0")).andExpect(status().isBadRequest());
            mvc.perform(get("/wardrobe/items").param("sort", "UNKNOWN")).andExpect(status().isBadRequest());
            mvc.perform(get("/wardrobe/items").param("season", "春", "未知")).andExpect(status().isBadRequest());
            verifyNoInteractions(controller);
            mvc.perform(get("/wardrobe/items")
                            .param("season", "春", "秋")
                            .param("sort", "RATING_DESC")
                            .param("categoryId", "9007199254740993"))
                    .andExpect(status().isOk());
        }
        var query = ArgumentCaptor.forClass(WardrobeItemQuery.class);
        verify(controller).listItems(eq("1"), query.capture());
        assertEquals(1, query.getValue().getPage());
        assertEquals(30, query.getValue().getPageSize());
        assertEquals(9007199254740993L, query.getValue().getCategoryId());
        assertEquals(List.of("春", "秋"), query.getValue().getSeason());
        assertEquals(WardrobeSort.RATING_DESC, query.getValue().getSort());
    }

    @Test
    void testTask_默认每页100条() throws Exception {
        TaskController controller = mock(TaskController.class);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc(controller).perform(get("/tasks").param("page", "3")).andExpect(status().isOk());
        }
        ArgumentCaptor<TaskPageQuery> query = ArgumentCaptor.forClass(TaskPageQuery.class);
        verify(controller).tasks(eq("1"), query.capture());
        assertEquals(3, query.getValue().getPage());
        assertEquals(100, query.getValue().getPageSize());
    }

    @Test
    void testWeread_统一pageSize并保持游标分页和上限20() throws Exception {
        WereadController controller = mock(WereadController.class);
        MockMvc mvc = mvc(controller);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc.perform(get("/weread/recent").param("cursor", "123:book").param("pageSize", "20"))
                    .andExpect(status().isOk());
            ArgumentCaptor<WereadRecentQuery> query = ArgumentCaptor.forClass(WereadRecentQuery.class);
            verify(controller).recent(eq("1"), query.capture());
            assertEquals("123:book", query.getValue().getCursor());
            assertEquals(20, query.getValue().getPageSize());
            assertEquals(Boolean.TRUE, query.getValue().getIncludeProgress());
            clearInvocations(controller);
            mvc.perform(get("/weread/recent").param("includeProgress", "false")).andExpect(status().isOk());
            verify(controller).recent(eq("1"), query.capture());
            assertEquals(Boolean.FALSE, query.getValue().getIncludeProgress());
            clearInvocations(controller);
            mvc.perform(get("/weread/recent").param("pageSize", "21")).andExpect(status().isBadRequest());
            mvc.perform(get("/weread/recent").param("size", "7")).andExpect(status().isBadRequest());
            verifyNoInteractions(controller);
        }
    }

    @Test
    void testEventRecord_非法分页不调用业务且直接CommonQuery也拒绝越界() throws Exception {
        var mapper = mock(top.aiolife.record.mapper.IEventRecordMapper.class);
        EventRecordService service =
                new EventRecordService(mapper, mock(top.aiolife.record.service.IAttachmentService.class));
        MockMvc mvc = mvc(new EventRecordController(service));
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            mvc.perform(get("/event-records").param("pageSize", "-1")).andExpect(status().isBadRequest());
            mvc.perform(get("/event-records").param("pageSize", "201")).andExpect(status().isBadRequest());
            mvc.perform(get("/event-records").param("page", "0")).andExpect(status().isBadRequest());
        }
        // 分页校验已下沉到 Service，非法请求在进入查询前即被拒绝。
        verifyNoInteractions(mapper);
        CommonQuery<Object> query = new CommonQuery<>();
        assertThrows(IllegalArgumentException.class, () -> query.setPage(0));
        assertThrows(IllegalArgumentException.class, () -> query.setPageSize(-1));
        assertThrows(IllegalArgumentException.class, () -> query.setPageSize(201));
        assertThrows(IllegalArgumentException.class, () -> query.setPageSize(null));
    }
}
