package top.aiolife.record.mcp;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import top.aiolife.core.exception.ApiException;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.mapper.ITaskMapper;
import top.aiolife.record.mcp.req.TaskListMcpReq;
import top.aiolife.record.mcp.req.TaskSaveMcpReq;
import top.aiolife.record.mcp.req.TaskUpdateMcpReq;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskDeleteReq;
import top.aiolife.record.pojo.req.TaskProjectCreateReq;
import top.aiolife.record.pojo.req.TaskStepReq;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.record.service.ITaskService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskMcpIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private TaskMcpTools tools;

    @Autowired
    private ITaskService tasks;

    @Autowired
    private ITaskMapper mapper;

    @Test
    void 项目和独立任务使用相同查询及关注入口() {
        var project = new TaskProjectCreateReq();
        project.setName("阅读计划");
        project.setColor("#568456");
        project.setIcon("book-open");
        var created = tasks.createProject(TEST_USER_ID, project);

        var create = new TaskSaveMcpReq();
        create.setTitle("选书");
        var standalone = tools.task_save(create);
        assertNull(standalone.getProjectId());
        create.setTitle("读完第一章");
        create.setProjectId(created.getId().toString());
        var linked = tools.task_save(create);
        assertEquals(created.getId(), linked.getProjectId());
        var req = request(linked);
        req.setIsStarred(1);
        var updated = tools.task_update(req);
        assertEquals(1, updated.getIsStarred());
        assertTrue(tasks.watched(TEST_USER_ID).stream()
                .anyMatch(row -> linked.getId().equals(row.getId())));
        var page = tools.task_list(new TaskListMcpReq());
        assertTrue(page.getItems().stream().anyMatch(row -> standalone.getId().equals(row.getId())));
        var listed = page.getItems().stream()
                .filter(row -> linked.getId().equals(row.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals(updated.getVersion(), listed.getVersion());
        assertEquals(1, listed.getIsStarred());
        assertEquals(created.getName(), listed.getProjectName());
    }

    @Test
    void 组合更新保留步骤与原始审计且拒绝旧版本() {
        var detail = createTask(TEST_USER_ID);
        var before = mapper.selectById(detail.getId());
        var req = request(detail);
        req.setStatus(2);
        req.setIsStarred(1);
        req.setPriority(2);
        var completed = tools.task_update(req);
        assertEquals(2, completed.getStatus());
        assertNotNull(completed.getCompletedAt());
        assertEquals(1, completed.getIsStarred());
        assertEquals(2, completed.getPriority());
        assertEquals(detail.getVersion() + 1, completed.getVersion());
        assertEquals(detail.getSteps(), completed.getSteps());
        assertEquals(detail.getTitle(), completed.getTitle());
        assertEquals(detail.getRemark(), completed.getRemark());
        assertEquals(detail.getStartTime(), completed.getStartTime());
        assertEquals(detail.getEndTime(), completed.getEndTime());
        var after = mapper.selectById(detail.getId());
        assertEquals(before.getCreateUser(), after.getCreateUser());
        assertEquals(before.getCreateTime(), after.getCreateTime());
        assertEquals(TEST_USER_ID, after.getUpdateUser());
        assertFalse(after.getUpdateTime().isBefore(before.getUpdateTime()));

        req.setStatus(0);
        req.setIsStarred(0);
        req.setPriority(0);
        assertThrows(ApiException.class, () -> tools.task_update(req));
        assertEquals(2, tasks.get(TEST_USER_ID, detail.getId()).getStatus());
        req.setVersion(completed.getVersion());
        var restored = tools.task_update(req);
        assertEquals(0, restored.getStatus());
        assertNull(restored.getCompletedAt());
        assertEquals(0, restored.getIsStarred());
        assertEquals(0, restored.getPriority());
    }

    @Test
    void 禁止修改他人任务且不会隐式新增() {
        var other = tasks.get(2L, createTask(2L).getId());
        var req = request(other);
        req.setStatus(2);
        assertThrows(ApiException.class, () -> tools.task_update(req));
        req.setPriority(2);
        assertThrows(ApiException.class, () -> tools.task_update(req));
        assertEquals(other, tasks.get(2L, other.getId()));
    }

    @Test
    void 已删除或不存在时失败且不新增() {
        var task = createTask(TEST_USER_ID);
        var deletion = new TaskDeleteReq();
        deletion.setVersion(task.getVersion());
        tasks.delete(TEST_USER_ID, task.getId(), deletion);
        long count = mapper.selectCount(null);
        var req = request(task);
        req.setStatus(2);
        assertThrows(ApiException.class, () -> tools.task_update(req));
        req.setId(Long.toString(Long.MAX_VALUE));
        assertThrows(ApiException.class, () -> tools.task_update(req));
        assertEquals(count, mapper.selectCount(null));
        assertNull(mapper.selectById(task.getId()));
    }

    private TaskUpdateMcpReq request(TaskVO task) {
        var req = new TaskUpdateMcpReq();
        req.setId(task.getId().toString());
        req.setVersion(task.getVersion());
        return req;
    }

    private TaskVO createTask(long owner) {
        var req = new TaskCreateReq();
        req.setTitle("保留原任务");
        req.setRemark("任务说明");
        req.setStatus(1);
        req.setPriority(1);
        req.setIsStarred(0);
        req.setPlannedDate(LocalDate.of(2026, 10, 20));
        req.setStartTime(req.getPlannedDate().atTime(9, 0));
        req.setEndTime(req.getPlannedDate().atTime(10, 0));
        var step = new TaskStepReq();
        step.setTitle("勾选后仍保留");
        step.setIsCompleted(1);
        req.setSteps(List.of(step));
        return tasks.create(owner, req);
    }
}
