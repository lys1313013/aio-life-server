package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentToken;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.enums.GoalTypeEnum;
import top.aiolife.record.pojo.req.CommonReq;
import top.aiolife.record.pojo.req.GoalCreateReq;
import top.aiolife.record.pojo.req.GoalEntryReq;
import top.aiolife.record.pojo.req.GoalProgressPreviewReq;
import top.aiolife.record.pojo.req.GoalProgressRefreshReq;
import top.aiolife.record.pojo.req.GoalUpdateReq;
import top.aiolife.record.pojo.req.HomePinReq;
import top.aiolife.record.pojo.req.HomePinnedOrderReq;
import top.aiolife.record.pojo.vo.GoalProgressPreviewVO;
import top.aiolife.record.pojo.vo.GoalVO;
import top.aiolife.record.service.GoalCycleService;
import top.aiolife.record.service.GoalProgressEvaluator;
import top.aiolife.record.service.GoalProgressService;
import top.aiolife.record.service.IGoalService;

/**
 * 目标管理控制器
 *
 * @author Lys
 * @date 2026-04-05
 */
@Tag(name = "目标 计划")
@RestController
@AllArgsConstructor
@RequestMapping("/goals")
public class GoalController {

    private final IGoalService goalService;
    private final GoalCycleService cycles;
    private final GoalProgressEvaluator progressEvaluator;
    private final GoalProgressService progressService;

    @GetMapping
    @Operation(summary = "查询目标列表", description = "返回目标列表，支持目标类型、进度状态及关键词筛选，按创建时间倒序。")
    public ApiResponse<List<GoalVO>> queryGoals(
            @CurrentUserId String userId,
            @Parameter(description = "目标周期类型", schema = @Schema(implementation = GoalTypeEnum.class))
                    @RequestParam(required = false)
                    Integer type,
            @Parameter(
                            description = "进度状态",
                            schema = @Schema(allowableValues = {"not_started", "in_progress", "completed", "on_hold"}))
                    @RequestParam(required = false)
                    String status,
            @Parameter(description = "匹配目标标题、描述或标签") @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer isPinned) {
        long owner = IdCodec.decode(userId);
        return ApiResponse.success(
                cycles.currentAll(owner, goalService.listForUser(owner, type, status, keyword, isPinned)));
    }

    @PostMapping
    @Operation(summary = "新增目标", description = "用户归属和审计信息由服务端设置；parentId 可关联父目标。响应返回创建后的目标及 ID。")
    public ApiResponse<GoalVO> createGoal(
            @CurrentUserId String userId, @Valid @RequestBody GoalCreateReq goalEntityReq) {
        cycles.validate(IdCodec.decode(userId), goalEntityReq.getCycleRule(), goalEntityReq.getViewMeasure());
        GoalEntity goalEntity = RecordApiConvertor.INSTANCE.fromGoalCreateReq(goalEntityReq);
        goalEntity = goalService.createForUser(IdCodec.decode(userId), goalEntity);
        return ApiResponse.success(cycles.current(goalEntity));
    }

    @PutMapping
    @Operation(summary = "更新目标", description = "按 id 局部更新。省略保留，显式 null 清空可空字段。自动模式的当前值由系统计算，切回手动会移除查询配置。")
    public ApiResponse<GoalVO> updateGoal(
            @CurrentUserId String userId, @Valid @RequestBody GoalUpdateReq goalEntityReq) {
        cycles.validate(IdCodec.decode(userId), goalEntityReq.getCycleRule(), goalEntityReq.getViewMeasure());
        GoalEntity goalEntity = goalService.updateForUser(IdCodec.decode(userId), goalEntityReq);
        return ApiResponse.success(cycles.current(goalEntity));
    }

    @PostMapping("/period/preview")
    @Operation(summary = "预览当前周期目标进度")
    public ApiResponse<GoalVO> previewPeriod(@CurrentUserId String userId, @Valid @RequestBody GoalCreateReq request) {
        return previewDraft(IdCodec.decode(userId), request, null);
    }

    @PostMapping("/{id}/period/preview")
    @Operation(summary = "预览编辑中的周期目标", description = "提交完整草稿，沿用本人目标的暂停、手动记录和历史周期，不保存修改。")
    public ApiResponse<GoalVO> previewEditedPeriod(
            @CurrentUserId String userId, @PathVariable String id, @Valid @RequestBody GoalCreateReq request) {
        long owner = IdCodec.decode(userId);
        return previewDraft(owner, request, goalService.owned(owner, IdCodec.decode(id)));
    }

    private ApiResponse<GoalVO> previewDraft(long owner, GoalCreateReq request, GoalEntity existing) {
        cycles.validate(owner, request.getCycleRule(), request.getViewMeasure());
        var goal = RecordApiConvertor.INSTANCE.fromGoalCreateReq(request);
        goal.setUserId(owner);
        if (existing != null) {
            goal.setId(existing.getId());
            if (goal.getStatus() == null) {
                goal.setStatus(existing.getStatus());
            }
        }
        progressEvaluator.validate(goal, existing);
        return ApiResponse.success(cycles.preview(goal));
    }

    @GetMapping("/{id}/period")
    @Operation(summary = "查看指定日期所在周期和每日实绩")
    public ApiResponse<GoalVO> period(
            @CurrentUserId String userId, @PathVariable String id, @RequestParam String date) {
        try {
            return ApiResponse.success(
                    cycles.period(IdCodec.decode(userId), IdCodec.decode(id), LocalDate.parse(date)));
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("日期格式应为 yyyy-MM-dd");
        }
    }

    @PutMapping("/{id}/entry")
    @Operation(summary = "设置手动目标指定日期的完成量")
    public ApiResponse<GoalVO> entry(
            @CurrentUserId String userId, @PathVariable String id, @Valid @RequestBody GoalEntryReq request) {
        return ApiResponse.success(cycles.record(IdCodec.decode(userId), IdCodec.decode(id), request));
    }

    @PostMapping("/progress/preview")
    @Operation(summary = "预览一次性目标自动进度", description = "使用当前用户凭据执行查询，返回数值、达标结果与绑定后的变量，不保存目标。")
    public ApiResponse<GoalProgressPreviewVO> previewProgress(
            @CurrentUserId String userId,
            @CurrentToken String token,
            @Valid @RequestBody GoalProgressPreviewReq request) {
        var goal = RecordApiConvertor.INSTANCE.fromGoalCreateReq(request);
        if ("view".equals(request.getProgressMode()) && request.getCycleRule() == null) {
            progressEvaluator.validate(goal);
            goal.setUserId(IdCodec.decode(userId));
            return ApiResponse.success(cycles.single(goal));
        }
        return ApiResponse.success(progressEvaluator.evaluate(goal, token));
    }

    @PostMapping("/progress/refresh")
    @Operation(summary = "刷新目标查询进度", description = "单批最多十个目标；每项查询失败保留成功快照并返回 progressError，配置变化时丢弃过期结果。")
    public ApiResponse<List<GoalVO>> refreshProgress(
            @CurrentUserId String userId,
            @CurrentToken String token,
            @Valid @RequestBody GoalProgressRefreshReq request) {
        long owner = IdCodec.decode(userId);
        return ApiResponse.success(cycles.currentAll(owner, progressService.refresh(owner, request.getIds(), token)));
    }

    @PostMapping("/batchDelete")
    @Operation(summary = "批量删除目标", description = "请求体 idList 为目标 ID 列表，仅逻辑删除当前用户拥有的目标。")
    public ApiResponse<Void> deleteGoals(@CurrentUserId String userId, @Valid @RequestBody CommonReq commonReq) {
        goalService.deleteForUser(IdCodec.decode(userId), commonReq.getIdList());
        return ApiResponse.success();
    }

    @Operation(summary = "设置目标置顶状态")
    @PutMapping("/{id}/pin")
    public ApiResponse<GoalVO> setPinned(
            @CurrentUserId String userId, @PathVariable String id, @Valid @RequestBody HomePinReq request) {
        return ApiResponse.success(cycles.current(
                goalService.setPinned(IdCodec.decode(userId), IdCodec.decode(id), request.getIsPinned())));
    }

    @Operation(summary = "调整置顶目标排序")
    @PutMapping("/pinned-order")
    public ApiResponse<Void> reorderPinned(
            @CurrentUserId String userId, @Valid @RequestBody HomePinnedOrderReq request) {
        goalService.reorderPinned(IdCodec.decode(userId), request.getIds());
        return ApiResponse.success();
    }
}
