package top.aiolife.record.api;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.web.CurrentUserIdArgumentResolver;
import top.aiolife.record.mapper.ITaskStepMapper;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.query.TaskProjectPageQuery;
import top.aiolife.record.pojo.req.TaskDeleteReq;
import top.aiolife.record.pojo.req.TaskProjectCreateReq;
import top.aiolife.record.pojo.req.TaskProjectUpdateReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TaskStepReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TaskControllerIntegrationTest extends BaseIntegrationTest {
    private static final String USER = "913952";

    @Autowired
    private TaskController api;

    @Autowired
    private ITaskStepMapper stepMapper;

    @Autowired
    private JsonMapper json;

    @Test
    void 保存任务与步骤的响应能直接用于下一次按版本勾选() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(api)
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setControllerAdvice(new ExceptionHandle())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(json))
                .build();
        var result = mvc.perform(
                        post("/tasks").contentType(MediaType.APPLICATION_JSON).content("""
                        {"title":"取快递","status":0,"priority":0,"isStarred":1,
                         "plannedDate":"2026-12-19","startTime":"2026-12-19 16:00:00",
                         "steps":[{"title":"确认取件码","isCompleted":0}]}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isString())
                .andExpect(jsonPath("$.data.steps[0].id").isString())
                .andExpect(jsonPath("$.data.plannedDate").value("2026-12-19"))
                .andExpect(jsonPath("$.data.startTime").value("2026-12-19 16:00:00"))
                .andExpect(jsonPath("$.data.version").value(0))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        var task = json.readTree(result).get("data");
        var change = """
                {"version":0,"stepId":"%s","isCompleted":1}
                """.formatted(task.at("/steps/0/id").asString());
        mvc.perform(put("/tasks/{id}/state", task.get("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(change))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.steps[0].isCompleted").value(1));
    }

    @Test
    void 任务可独立创建加入项目再随项目删除解除归属() {
        var task = assertSuccessWithData(api.create(USER, draft()));
        assertNull(task.getProjectId());
        String id = task.getId().toString();
        var project = assertSuccessWithData(api.createProject(USER, project()));
        assertEquals(0, project.getTotalCount());
        var edit = draft();
        edit.setProjectId(project.getId());
        edit.getSteps().getFirst().setId(task.getSteps().getFirst().getId());
        var changed = assertSuccessWithData(api.update(USER, id, edit));
        assertEquals(task.getSteps(), changed.getSteps());
        assertEquals(project.getName(), changed.getProjectName());
        assertEquals(1, changed.getVersion());
        var rename = new TaskProjectUpdateReq();
        rename.setVersion(0);
        rename.setName("更名");
        rename.setIcon("plane");
        rename.setColor("#123456");
        var renamed =
                assertSuccessWithData(api.updateProject(USER, project.getId().toString(), rename));
        assertEquals(1, renamed.getTotalCount());
        assertNull(renamed.getCoverKey());
        assertEquals("更名", api.get(USER, id).getData().getProjectName());
        var complete = change(1, 2);
        var done = assertSuccessWithData(api.state(USER, id, complete));
        var summary = assertSuccessWithData(api.projects(USER, new TaskProjectPageQuery()))
                .getItems()
                .getFirst();
        assertEquals(1, summary.getCompletedCount());
        assertSuccess(api.deleteProject(USER, project.getId().toString(), delete(1)));
        var independent = assertSuccessWithData(api.tasks(USER, new TaskPageQuery()))
                .getItems()
                .getFirst();
        assertNull(independent.getProjectId());
        assertNull(independent.getProjectName());
        assertEquals(done.getCompletedAt(), independent.getCompletedAt());
        assertEquals(done.getCoverKey(), independent.getCoverKey());
        assertEquals(done.getSteps(), independent.getSteps());
        assertEquals(3, independent.getVersion());
        assertSuccess(api.delete(USER, id, delete(3)));
        assertNull(stepMapper.selectById(task.getSteps().getFirst().getId()));
        assertTrue(api.tasks(USER, new TaskPageQuery()).getData().getItems().isEmpty());
    }

    @Test
    void 编辑保留步骤标识且可显式清除选填字段() {
        var input = draft();
        input.setRemark("备注");
        input.setPlannedDate(LocalDate.of(2026, 12, 19));
        input.setStartTime(input.getPlannedDate().atTime(16, 30));
        input.setEndTime(input.getStartTime().plusHours(1));
        input.setDueDate(input.getPlannedDate().plusDays(1));
        input.setSteps(List.of(step("甲"), step("乙")));
        var task = assertSuccessWithData(api.create(USER, input));
        assertEquals(input.getStartTime(), task.getStartTime());
        var other = task.getSteps().getLast();
        var edit = draft();
        edit.setCoverKey(null);
        edit.getSteps().getFirst().setId(other.getId());
        var saved = assertSuccessWithData(api.update(USER, task.getId().toString(), edit));
        assertNull(saved.getPlannedDate());
        assertNull(saved.getStartTime());
        assertNull(saved.getEndTime());
        assertNull(saved.getDueDate());
        assertNull(saved.getCoverKey());
        assertNull(saved.getRemark());
        assertEquals(other.getId(), saved.getSteps().getFirst().getId());
        assertEquals(0, saved.getSteps().getFirst().getSortOrder());
        assertNull(stepMapper.selectById(task.getSteps().getFirst().getId()));
    }

    @Test
    void 关注按任务排序并排除已完成项且重开清空完成时刻() {
        var first = assertSuccessWithData(api.create(USER, draft()));
        var high = draft();
        high.setPriority(2);
        var second = assertSuccessWithData(api.create(USER, high));
        assertEquals(List.of(second, first), assertSuccessWithData(api.watched(USER)));
        String id = first.getId().toString();
        var done = assertSuccessWithData(api.state(USER, id, change(0, 2)));
        assertNotNull(done.getCompletedAt());
        assertEquals(List.of(second), api.watched(USER).getData());
        var repeated = api.state(USER, id, change(1, 2)).getData();
        assertEquals(done.getCompletedAt(), repeated.getCompletedAt());
        var reopened = api.state(USER, id, change(2, 1)).getData();
        assertNull(reopened.getCompletedAt());
        assertEquals(1, reopened.getStatus());
        var toggle = new TaskStateReq();
        toggle.setVersion(3);
        toggle.setStepId(first.getSteps().getFirst().getId());
        toggle.setIsCompleted(1);
        toggle.setIsStarred(0);
        var changed = api.state(USER, id, toggle).getData();
        assertEquals(1, changed.getSteps().getFirst().getIsCompleted());
        assertEquals(1, changed.getStatus());
        assertEquals(4, changed.getVersion());
        assertEquals(List.of(second), api.watched(USER).getData());
    }

    @Test
    void 拒绝旧版本和跨用户归属以及跨任务步骤() {
        var task = api.create(USER, draft()).getData();
        String id = task.getId().toString();
        var foreign = api.createProject("99", project()).getData();
        var edit = draft();
        edit.setProjectId(foreign.getId());
        assertThrows(ApiException.class, () -> api.create(USER, edit));
        assertThrows(ApiException.class, () -> api.update(USER, id, edit));
        assertThrows(ApiException.class, () -> api.get("99", id));
        assertThrows(ApiException.class, () -> api.delete("99", id, delete(0)));
        var other = api.create(USER, draft()).getData();
        edit.setProjectId(null);
        edit.getSteps().getFirst().setId(other.getSteps().getFirst().getId());
        assertThrows(ApiException.class, () -> api.update(USER, id, edit));
        var state = change(0, 1);
        state.setStepId(other.getSteps().getFirst().getId());
        state.setIsCompleted(1);
        assertThrows(ApiException.class, () -> api.state(USER, id, state));
        assertEquals(task, api.get(USER, id).getData());
        api.state(USER, id, change(0, 2));
        assertThrows(ApiException.class, () -> api.update(USER, id, draft()));
        assertThrows(ApiException.class, () -> api.state(USER, id, change(0, 1)));
        assertThrows(ApiException.class, () -> api.delete(USER, id, delete(0)));
        assertEquals(2, api.get(USER, id).getData().getStatus());
    }

    @Test
    void 计划时间必须同日递增() {
        var input = draft();
        var day = LocalDate.of(2026, 12, 10);
        input.setStartTime(day.atTime(14, 0));
        assertThrows(ApiException.class, () -> api.create(USER, input));
        input.setPlannedDate(day);
        input.setEndTime(day.atTime(13, 0));
        assertThrows(ApiException.class, () -> api.create(USER, input));
        input.setEndTime(day.plusDays(1).atStartOfDay());
        assertThrows(ApiException.class, () -> api.create(USER, input));
    }

    private static TaskProjectCreateReq project() {
        var project = new TaskProjectCreateReq();
        project.setName("露营");
        project.setIcon("tent-tree");
        project.setColor("#2c9274");
        project.setCoverKey("camping");
        return project;
    }

    private static TaskUpdateReq draft() {
        var draft = new TaskUpdateReq();
        draft.setVersion(0);
        draft.setTitle("整理装备");
        draft.setStatus(1);
        draft.setPriority(0);
        draft.setIsStarred(1);
        draft.setCoverKey("reading");
        draft.setSteps(List.of(step("收拾背包")));
        return draft;
    }

    private static TaskStepReq step(String title) {
        var step = new TaskStepReq();
        step.setTitle(title);
        step.setIsCompleted(0);
        return step;
    }

    private static TaskStateReq change(int version, int status) {
        var req = new TaskStateReq();
        req.setVersion(version);
        req.setStatus(status);
        return req;
    }

    private static TaskDeleteReq delete(int version) {
        var req = new TaskDeleteReq();
        req.setVersion(version);
        return req;
    }
}
