package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.query.TaskProjectPageQuery;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskDeleteReq;
import top.aiolife.record.pojo.req.TaskProjectCreateReq;
import top.aiolife.record.pojo.req.TaskProjectUpdateReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.pojo.vo.TaskProjectVO;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.record.service.ITaskService;

@Tag(name = "待办")
@RestController
@RequiredArgsConstructor
@RequestMapping("/tasks")
public class TaskController {

    private final ITaskService taskService;

    @GetMapping
    @Operation(summary = "分页查询任务")
    public ApiResponse<PageResp<TaskVO>> tasks(
            @CurrentUserId String userId,
            @QueryParams TaskPageQuery query) {
        return ApiResponse.success(taskService.tasks(IdCodec.decode(userId), query));
    }

    @GetMapping("/watched")
    @Operation(summary = "查询关注的未完成任务")
    public ApiResponse<List<TaskVO>> watched(
            @CurrentUserId String userId) {
        return ApiResponse.success(taskService.watched(IdCodec.decode(userId)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询任务详情")
    public ApiResponse<TaskVO> get(
            @CurrentUserId String userId,
            @PathVariable("id") String id) {
        return ApiResponse.success(taskService.get(IdCodec.decode(userId), IdCodec.decode(id)));
    }

    @PostMapping
    @Operation(summary = "新增任务")
    public ApiResponse<TaskVO> create(
            @CurrentUserId String userId,
            @Valid @RequestBody TaskCreateReq req) {
        return ApiResponse.success(taskService.create(IdCodec.decode(userId), req));
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新任务和步骤", description = "按版本完整替换任务。省略可选字段或传 null 会清空该字段。steps 必传，空数组清空步骤。")
    public ApiResponse<TaskVO> update(
            @CurrentUserId String userId,
            @PathVariable("id") String id,
            @Valid @RequestBody TaskUpdateReq req) {
        return ApiResponse.success(taskService.update(IdCodec.decode(userId), IdCodec.decode(id), req));
    }

    @PutMapping("/{id}/state")
    @Operation(summary = "更新任务阶段、关注或步骤状态", description = "仅修改提交的状态，不能传 null。修改步骤时同时提交 stepId 和 isCompleted。")
    public ApiResponse<TaskVO> state(
            @CurrentUserId String userId,
            @PathVariable("id") String id,
            @Valid @RequestBody TaskStateReq req) {
        return ApiResponse.success(taskService.state(IdCodec.decode(userId), IdCodec.decode(id), req));
    }

    @PostMapping("/{id}/delete")
    @Operation(summary = "删除任务及步骤")
    public ApiResponse<Void> delete(
            @CurrentUserId String userId,
            @PathVariable("id") String id,
            @Valid @RequestBody TaskDeleteReq req) {
        taskService.delete(IdCodec.decode(userId), IdCodec.decode(id), req);
        return ApiResponse.success();
    }

    @GetMapping("/projects")
    @Operation(summary = "分页查询项目和任务进度")
    public ApiResponse<PageResp<TaskProjectVO>> projects(
            @CurrentUserId String userId,
            @QueryParams TaskProjectPageQuery query) {
        return ApiResponse.success(taskService.projects(IdCodec.decode(userId), query));
    }

    @PostMapping("/projects")
    @Operation(summary = "新增任务项目")
    public ApiResponse<TaskProjectVO> createProject(
            @CurrentUserId String userId,
            @Valid @RequestBody TaskProjectCreateReq req) {
        return ApiResponse.success(taskService.createProject(IdCodec.decode(userId), req));
    }

    @PutMapping("/projects/{id}")
    @Operation(summary = "更新任务项目", description = "按版本完整替换项目设置。省略 coverKey 或传 null 会清空封面。")
    public ApiResponse<TaskProjectVO> updateProject(
            @CurrentUserId String userId,
            @PathVariable("id") String id,
            @Valid @RequestBody TaskProjectUpdateReq req) {
        return ApiResponse.success(taskService.updateProject(IdCodec.decode(userId), IdCodec.decode(id), req));
    }

    @PostMapping("/projects/{id}/delete")
    @Operation(summary = "删除项目并保留其任务")
    public ApiResponse<Void> deleteProject(
            @CurrentUserId String userId,
            @PathVariable("id") String id,
            @Valid @RequestBody TaskDeleteReq req) {
        taskService.deleteProject(IdCodec.decode(userId), IdCodec.decode(id), req);
        return ApiResponse.success();
    }
}
