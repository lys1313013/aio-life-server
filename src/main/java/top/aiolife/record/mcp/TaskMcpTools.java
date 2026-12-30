package top.aiolife.record.mcp;

import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import lombok.RequiredArgsConstructor;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.query.PaginationRequest;
import top.aiolife.core.resq.PageResp;
import top.aiolife.mcp.annotation.McpTool;
import top.aiolife.mcp.annotation.McpToolProvider;
import top.aiolife.record.mcp.req.TaskListMcpReq;
import top.aiolife.record.mcp.req.TaskSaveMcpReq;
import top.aiolife.record.mcp.req.TaskUpdateMcpReq;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.query.TaskProjectPageQuery;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TaskStepReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.pojo.vo.TaskProjectVO;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.record.service.ITaskService;

@McpToolProvider
@RequiredArgsConstructor
public class TaskMcpTools {
    private final ITaskService tasks;

    @McpTool("分页查询当前用户的项目，返回 items/total。新增任务时可选用其中的项目 ID")
    public PageResp<TaskProjectVO> task_project_list(TaskListMcpReq req) {
        var query = new TaskProjectPageQuery();
        query.setPage(req.getPage() == null ? 1 : req.getPage());
        query.setPageSize(req.getPageSize() == null ? 10 : req.getPageSize());
        PaginationRequest.validate(query.getPage(), query.getPageSize(), 100);
        return tasks.projects(StpUtil.getLoginIdAsLong(), query);
    }

    @McpTool("分页查询当前用户的全部任务，包含独立任务与项目任务。根据 items/total 继续翻页，修改前读取任务 id 和 version")
    public PageResp<TaskVO> task_list(TaskListMcpReq req) {
        var query = new TaskPageQuery();
        query.setPage(req.getPage() == null ? 1 : req.getPage());
        query.setPageSize(req.getPageSize() == null ? 10 : req.getPageSize());
        PaginationRequest.validate(query.getPage(), query.getPageSize(), 100);
        return tasks.tasks(StpUtil.getLoginIdAsLong(), query);
    }

    @McpTool("创建待开始的任务。省略 projectId 创建独立任务，返回创建后的任务")
    public TaskVO task_save(TaskSaveMcpReq req) {
        var task = new TaskCreateReq();
        task.setTitle(req.getTitle());
        task.setProjectId(IdCodec.decodeOrNull(req.getProjectId()));
        task.setStatus(0);
        task.setPriority(req.getPriority() == null ? 0 : req.getPriority());
        task.setIsStarred(req.getIsStarred() == null ? 0 : req.getIsStarred());
        task.setPlannedDate(req.getPlannedDate());
        task.setDueDate(req.getDueDate());
        task.setSteps(List.of());
        return tasks.create(StpUtil.getLoginIdAsLong(), task);
    }

    @McpTool("更新已有任务并返回最新任务。id、version 必填，title/status/priority/isStarred 至少传一项，省略保留，不接受 null")
    public TaskVO task_update(TaskUpdateMcpReq req) {
        if (req.getTitle() == null
                && req.getPriority() == null
                && req.getStatus() == null
                && req.getIsStarred() == null) {
            throw new IllegalArgumentException("至少提供一个要修改的任务字段");
        }
        long userId = StpUtil.getLoginIdAsLong();
        long id = IdCodec.decode(req.getId());
        if (req.getTitle() == null && req.getPriority() == null) {
            var state = new TaskStateReq();
            state.setVersion(req.getVersion());
            state.setIsStarred(req.getIsStarred());
            state.setStatus(req.getStatus());
            return tasks.state(userId, id, state);
        }

        // 完整编辑使用调用方确认过的版本，保留未编辑字段与每个步骤的原始 ID。
        var current = tasks.get(userId, id);
        if (!current.getVersion().equals(req.getVersion())) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, "任务版本不匹配，请重新查询后再试");
        }
        var edit = new TaskUpdateReq();
        edit.setVersion(req.getVersion());
        edit.setTitle(req.getTitle() == null ? current.getTitle() : req.getTitle());
        edit.setPriority(req.getPriority() == null ? current.getPriority() : req.getPriority());
        edit.setStatus(req.getStatus() == null ? current.getStatus() : req.getStatus());
        edit.setIsStarred(req.getIsStarred() == null ? current.getIsStarred() : req.getIsStarred());
        edit.setProjectId(current.getProjectId());
        edit.setRemark(current.getRemark());
        edit.setPlannedDate(current.getPlannedDate());
        edit.setStartTime(current.getStartTime());
        edit.setEndTime(current.getEndTime());
        edit.setDueDate(current.getDueDate());
        edit.setCoverKey(current.getCoverKey());
        edit.setSteps(current.getSteps().stream()
                .map(step -> {
                    var item = new TaskStepReq();
                    item.setId(step.getId());
                    item.setTitle(step.getTitle());
                    item.setIsCompleted(step.getIsCompleted());
                    return item;
                })
                .toList());
        return tasks.update(userId, id, edit);
    }
}
