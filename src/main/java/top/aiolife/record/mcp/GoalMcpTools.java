package top.aiolife.record.mcp;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.mcp.annotation.McpTool;
import top.aiolife.mcp.annotation.McpToolProvider;
import top.aiolife.record.mcp.req.GoalProgressUpdateMcpReq;
import top.aiolife.record.mcp.req.GoalQueryMcpReq;
import top.aiolife.record.mcp.vo.GoalMcpVO;
import top.aiolife.record.mcp.vo.GoalPageMcpVO;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.enums.GoalTypeEnum;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.vo.GoalVO;
import top.aiolife.record.service.GoalCycleService;
import top.aiolife.record.service.GoalProgressEvaluator;
import top.aiolife.record.service.IGoalService;

/**
 * 目标 MCP 工具
 *
 * @author Lys
 * @date 2026/08/30
 */
@McpToolProvider
@RequiredArgsConstructor
public class GoalMcpTools {

    private final IGoalService goalService;
    private final GoalCycleService cycles;

    @McpTool("分页查询目标列表及进度，返回中文语义的目标类型与状态，含父子层级（parentId）与子目标完成情况，供 AI 感知用户正在追求什么")
    public GoalPageMcpVO goal_query(GoalQueryMcpReq req) {
        long userId = StpUtil.getLoginIdAsLong();

        LambdaQueryWrapper<GoalEntity> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(GoalEntity::getUserId, userId);
        queryWrapper.eq(GoalEntity::getIsDeleted, 0);
        if (req.getType() != null) {
            queryWrapper.eq(GoalEntity::getType, req.getType());
        }
        if (req.getStatus() != null) {
            queryWrapper.eq(GoalEntity::getStatus, ProgressStatusEnum.fromCode(req.getStatus()));
        }
        if (StringUtils.hasText(req.getKeyword())) {
            String keyword = req.getKeyword().trim();
            queryWrapper.and(wrapper -> {
                IlikeQuery.anyOf(wrapper, keyword, GoalEntity::getTitle, GoalEntity::getDescription);
                wrapper.or();
                IlikeQuery.anyOfAsText(wrapper, keyword, GoalEntity::getTags);
            });
        }
        if (req.getYear() != null) {
            queryWrapper.eq(GoalEntity::getYear, req.getYear());
        }
        if (req.getMonth() != null) {
            queryWrapper.eq(GoalEntity::getMonth, req.getMonth());
        }
        QueryOrder.descNullsLast(queryWrapper, GoalEntity::getCreateTime, GoalEntity::getId);

        int pageNo = req.getPage() == null ? 1 : req.getPage();
        int size = req.getPageSize() == null ? 10 : Math.min(req.getPageSize(), 100);
        Page<GoalEntity> page = goalService.page(new Page<>(pageNo, size), queryWrapper);

        // 批量统计当前页各目标的子目标完成情况
        List<Long> ids = page.getRecords().stream().map(GoalEntity::getId).toList();
        Map<Long, long[]> childStats = ids.isEmpty()
                ? Map.of()
                : goalService
                        .lambdaQuery()
                        .select(GoalEntity::getParentId, GoalEntity::getStatus)
                        .in(GoalEntity::getParentId, ids)
                        .eq(GoalEntity::getIsDeleted, 0)
                        .list()
                        .stream()
                        .collect(Collectors.groupingBy(
                                GoalEntity::getParentId,
                                Collectors.collectingAndThen(Collectors.toList(), children -> new long[] {
                                    children.stream()
                                            .filter(c -> c.getStatus() == ProgressStatusEnum.COMPLETED)
                                            .count(),
                                    children.size()
                                })));

        List<GoalMcpVO> records = cycles.currentAll(userId, page.getRecords()).stream()
                .map(entity -> toMcpVO(entity, childStats.get(entity.getId())))
                .toList();
        return GoalPageMcpVO.builder().records(records).total(page.getTotal()).build();
    }

    @McpTool(
            "更新一次性目标进展：修改当前进度值和/或状态（in_progress/completed/on_hold），省略保留，不接受 null，目标须属于当前用户；已完成时自动记录完成时间并补齐进度，进行中时清除完成时间")
    public String goal_progress_update(GoalProgressUpdateMcpReq req) {
        if (req.getGoalId() == null) {
            throw new IllegalArgumentException("目标ID不能为空");
        }
        if (req.getCurrentValue() == null && !StringUtils.hasText(req.getStatus())) {
            throw new IllegalArgumentException("currentValue 与 status 至少传一个");
        }

        long userId = StpUtil.getLoginIdAsLong();
        GoalEntity goal = goalService
                .lambdaQuery()
                .eq(GoalEntity::getId, req.getGoalId())
                .eq(GoalEntity::getUserId, userId)
                .eq(GoalEntity::getIsDeleted, 0)
                .one();
        if (goal == null) {
            throw new IllegalArgumentException("目标不存在或无权限访问该目标");
        }

        if (goal.getCycleRule() != null) {
            throw new IllegalArgumentException("周期目标请按日期记录进度");
        }
        if ("graphql".equals(goal.getProgressMode()) || "view".equals(goal.getProgressMode())) {
            throw new IllegalArgumentException("自动查询目标请使用目标进度刷新接口，不允许手动覆盖计算值");
        }
        ProgressStatusEnum targetStatus = null;
        if (StringUtils.hasText(req.getStatus())) {
            targetStatus = parseStatus(req.getStatus());
            ProgressStatusEnum currentStatus = goal.getStatus();
            // 仅允许「未开始 / 进行中」状态流转，已完成/搁置需先恢复为进行中
            if (currentStatus != ProgressStatusEnum.NOT_STARTED && currentStatus != ProgressStatusEnum.IN_PROGRESS) {
                throw new IllegalArgumentException("目标当前状态为「" + statusLabel(currentStatus) + "」，不允许直接变更状态");
            }
        }

        LambdaUpdateWrapper<GoalEntity> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(GoalEntity::getId, goal.getId());
        updateWrapper.eq(GoalEntity::getUserId, userId);
        updateWrapper.eq(GoalEntity::getIsDeleted, 0);
        updateWrapper.eq(GoalEntity::getProgressMode, "manual");
        updateWrapper.eq(GoalEntity::getProgressVersion, goal.getProgressVersion());
        updateWrapper.set(GoalEntity::getUpdateTime, LocalDateTime.now());
        updateWrapper.set(GoalEntity::getUpdateUser, userId);

        BigDecimal currentValue = req.getCurrentValue();
        GoalProgressEvaluator.validateNumber(currentValue);
        if (targetStatus == ProgressStatusEnum.COMPLETED) {
            updateWrapper.set(GoalEntity::getCompletedAt, LocalDateTime.now());
            if (currentValue == null && goal.getTargetValue() != null) {
                currentValue = goal.getTargetValue();
            }
        } else if (targetStatus == ProgressStatusEnum.IN_PROGRESS) {
            updateWrapper.set(GoalEntity::getCompletedAt, null);
        }
        if (currentValue != null) {
            updateWrapper.set(GoalEntity::getCurrentValue, currentValue);
        }
        if (targetStatus != null) {
            updateWrapper.set(GoalEntity::getStatus, targetStatus);
        }
        if (!goalService.update(updateWrapper)) {
            throw new IllegalArgumentException("目标配置已变化，请重新加载");
        }

        StringBuilder message = new StringBuilder("目标「").append(goal.getTitle()).append("」");
        if (currentValue != null) {
            message.append("进度已更新：").append(currentValue);
            if (goal.getTargetValue() != null) {
                message.append("/").append(goal.getTargetValue());
            }
        }
        if (targetStatus != null) {
            if (currentValue != null) {
                message.append("，");
            }
            message.append("状态已变更为：").append(targetStatus.getDesc());
        }
        return message.toString();
    }

    private GoalMcpVO toMcpVO(GoalVO entity, long[] childStats) {
        GoalMcpVO vo = new GoalMcpVO();
        vo.setId(entity.getId());
        vo.setType(typeLabel(entity.getType()));
        vo.setTitle(entity.getTitle());
        vo.setDescription(entity.getDescription());
        vo.setStatus(statusLabel(entity.getStatus()));
        vo.setTargetValue(entity.getTargetValue());
        vo.setCurrentValue(entity.getCurrentValue());
        vo.setPeriodStart(entity.getPeriodStart());
        vo.setPeriodEnd(entity.getPeriodEnd());
        vo.setCycleState(entity.getCycleState());
        vo.setProgressMode(entity.getProgressMode());
        vo.setTargetOperator(entity.getTargetOperator());
        vo.setProgressCheckedAt(entity.getProgressCheckedAt());
        vo.setProgressError(entity.getProgressError());
        vo.setYear(entity.getYear());
        vo.setMonth(entity.getMonth());
        vo.setDay(entity.getDay());
        vo.setParentId(entity.getParentId());
        vo.setStartDate(entity.getStartDate());
        vo.setEndDate(entity.getEndDate());
        vo.setCompletedAt(entity.getCompletedAt());
        vo.setTags(entity.getTags());
        if (childStats != null) {
            vo.setCompletedCount((int) childStats[0]);
            vo.setTotalCount((int) childStats[1]);
        } else {
            vo.setCompletedCount(0);
            vo.setTotalCount(0);
        }
        return vo;
    }

    private ProgressStatusEnum parseStatus(String label) {
        // 本工具仅允许流转到 进行中 / 已完成 / 搁置，不支持回退为未开始
        for (ProgressStatusEnum value : new ProgressStatusEnum[] {
            ProgressStatusEnum.IN_PROGRESS, ProgressStatusEnum.COMPLETED, ProgressStatusEnum.ON_HOLD
        }) {
            if (value.getCode().equals(label)) {
                return value;
            }
        }
        throw new IllegalArgumentException("状态仅支持：in_progress / completed / on_hold");
    }

    private String typeLabel(Integer code) {
        if (code == null) {
            return null;
        }
        for (GoalTypeEnum value : GoalTypeEnum.values()) {
            if (value.getCode().equals(code)) {
                return value.getDesc();
            }
        }
        return String.valueOf(code);
    }

    private String statusLabel(ProgressStatusEnum status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case NOT_STARTED -> "待开始";
            case IN_PROGRESS -> "进行中";
            case COMPLETED -> "已完成";
            case ON_HOLD -> "搁置";
        };
    }
}
