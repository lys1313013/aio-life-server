package top.aiolife.record.mcp;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.mcp.req.TaskListMcpReq;
import top.aiolife.record.mcp.req.TaskSaveMcpReq;
import top.aiolife.record.mcp.req.TaskUpdateMcpReq;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.pojo.vo.TaskProjectVO;
import top.aiolife.record.pojo.vo.TaskStepVO;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.record.service.ITaskService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class TaskMcpToolsTest {
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final long TASK = 2112457917496135682L;
    private final ITaskService service = mock(ITaskService.class);
    private final TaskMcpTools tools = new TaskMcpTools(service);
    private MockedStatic<StpUtil> login;

    @BeforeEach
    void setUp() {
        login = mockStatic(StpUtil.class);
        login.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
    }

    @AfterEach
    void tearDown() {
        login.close();
    }

    @AfterAll
    static void closeValidator() {
        FACTORY.close();
    }

    @Test
    void 分页保留任务与步骤和总数且项目使用相同分页边界() {
        var row = current();
        when(service.tasks(eq(1L), any())).thenReturn(PageResp.of(List.of(row), 205L));
        var req = new TaskListMcpReq();
        var first = tools.task_list(req);
        assertEquals("步骤", first.getItems().getFirst().getSteps().getFirst().getTitle());
        assertEquals(205L, first.getTotal());
        req.setPage(2);
        req.setPageSize(100);
        assertEquals(row.getId(), tools.task_list(req).getItems().getFirst().getId());
        var pages = ArgumentCaptor.forClass(TaskPageQuery.class);
        verify(service, times(2)).tasks(eq(1L), pages.capture());
        assertEquals(1, pages.getAllValues().getFirst().getPage());
        assertEquals(10, pages.getAllValues().getFirst().getPageSize());
        assertEquals(2, pages.getValue().getPage());
        assertEquals(100, pages.getValue().getPageSize());

        var project = new TaskProjectVO();
        project.setId(TASK + 1);
        when(service.projects(eq(1L), any())).thenReturn(PageResp.of(List.of(project), 101L));
        assertEquals(
                project.getId(),
                tools.task_project_list(req).getItems().getFirst().getId());
        verify(service).projects(eq(1L), argThat(q -> q.getPage() == 2 && q.getPageSize() == 100));

        req.setPageSize(101);
        assertThrows(IllegalArgumentException.class, () -> tools.task_list(req));
        assertThrows(IllegalArgumentException.class, () -> tools.task_project_list(req));
    }

    @Test
    void 创建独立任务或按项目ID创建() {
        var req = new TaskSaveMcpReq();
        req.setTitle("任务");
        tools.task_save(req);
        req.setProjectId("9007199254740993");
        req.setPriority(2);
        req.setIsStarred(1);
        req.setPlannedDate(LocalDate.of(2026, 12, 19));
        req.setDueDate(LocalDate.of(2026, 12, 20));
        tools.task_save(req);
        var requests = ArgumentCaptor.forClass(TaskCreateReq.class);
        verify(service, times(2)).create(eq(1L), requests.capture());
        var first = requests.getAllValues().getFirst();
        assertNull(first.getProjectId());
        assertEquals(0, first.getPriority());
        assertEquals(0, first.getStatus());
        assertEquals(0, first.getIsStarred());
        assertTrue(first.getSteps().isEmpty());
        assertEquals(9007199254740993L, requests.getValue().getProjectId());
        assertEquals(2, requests.getValue().getPriority());
        assertEquals(1, requests.getValue().getIsStarred());
        assertEquals(req.getPlannedDate(), requests.getValue().getPlannedDate());
        assertEquals(req.getDueDate(), requests.getValue().getDueDate());
    }

    @Test
    void 组合更新保留未改字段和步骤及长ID并写入零值() {
        var row = current();
        when(service.get(1L, TASK)).thenReturn(row);
        var req = request();
        req.setPriority(0);
        req.setIsStarred(0);
        req.setStatus(0);
        tools.task_update(req);
        var captured = ArgumentCaptor.forClass(TaskUpdateReq.class);
        verify(service).update(eq(1L), eq(TASK), captured.capture());
        var actual = captured.getValue();
        assertEquals(req.getVersion(), actual.getVersion());
        assertEquals(0, actual.getPriority());
        assertEquals(0, actual.getIsStarred());
        assertEquals(0, actual.getStatus());
        assertEquals(row.getTitle(), actual.getTitle());
        assertEquals(row.getRemark(), actual.getRemark());
        assertEquals(row.getProjectId(), actual.getProjectId());
        assertEquals(row.getCoverKey(), actual.getCoverKey());
        assertEquals(row.getPlannedDate(), actual.getPlannedDate());
        assertEquals(row.getStartTime(), actual.getStartTime());
        assertEquals(row.getEndTime(), actual.getEndTime());
        assertEquals(row.getDueDate(), actual.getDueDate());
        var step = actual.getSteps().getFirst();
        assertEquals(TASK + 2, step.getId());
        assertEquals("步骤", step.getTitle());
        assertEquals(1, step.getIsCompleted());
    }

    @Test
    void 调用者版本必须与合并字段所用快照一致() {
        var req = request();
        req.setTitle("新标题");
        req.setVersion(1);
        when(service.get(1L, TASK)).thenReturn(current());
        assertThrows(ApiException.class, () -> tools.task_update(req));
        verify(service).get(1L, TASK);
        verifyNoMoreInteractions(service);
    }

    @Test
    void 仅完成时使用状态接口且不附带其他字段() {
        var req = request();
        req.setStatus(2);
        tools.task_update(req);
        var captured = ArgumentCaptor.forClass(TaskStateReq.class);
        verify(service).state(eq(1L), eq(TASK), captured.capture());
        assertEquals(2, captured.getValue().getStatus());
        assertNull(captured.getValue().getIsStarred());
        assertNull(captured.getValue().getStepId());
        verifyNoMoreInteractions(service);
    }

    @Test
    void 空修改与超范围ID不调用服务() {
        var req = request();
        assertThrows(IllegalArgumentException.class, () -> tools.task_update(req));
        req.setStatus(2);
        req.setId("9223372036854775808");
        assertThrows(ApiException.class, () -> tools.task_update(req));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "1.5", "abc", " 1"})
    void 参数校验拒绝非法ID(String id) {
        var req = request();
        req.setId(id);
        req.setStatus(1);
        assertFalse(FACTORY.getValidator().validate(req).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 3, 10, 21})
    void 参数校验拒绝非法优先级与状态(int value) {
        var validator = FACTORY.getValidator();
        var req = request();
        req.setPriority(value);
        assertFalse(validator.validate(req).isEmpty());
        req.setPriority(0);
        req.setStatus(value);
        assertFalse(validator.validate(req).isEmpty());
        req.setStatus(0);
        req.setIsStarred(value);
        assertFalse(validator.validate(req).isEmpty());
        req.setIsStarred(0);
        assertTrue(validator.validate(req).isEmpty());
    }

    private TaskUpdateMcpReq request() {
        var req = new TaskUpdateMcpReq();
        req.setId(Long.toString(TASK));
        req.setVersion(0);
        return req;
    }

    private TaskVO current() {
        var row = new TaskVO();
        row.setId(TASK);
        row.setVersion(0);
        row.setTitle("任务");
        row.setRemark("备注");
        row.setProjectId(TASK + 1);
        row.setCoverKey("design");
        row.setPlannedDate(LocalDate.of(2026, 12, 19));
        row.setStartTime(row.getPlannedDate().atTime(10, 0));
        row.setEndTime(row.getPlannedDate().atTime(11, 0));
        row.setDueDate(row.getPlannedDate().plusDays(1));
        var step = new TaskStepVO();
        step.setId(TASK + 2);
        step.setTitle("步骤");
        step.setIsCompleted(1);
        row.setSteps(List.of(step));
        return row;
    }
}
