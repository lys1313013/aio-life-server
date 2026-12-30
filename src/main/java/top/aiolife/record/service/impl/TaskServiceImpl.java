package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.convertor.TaskConvertor;
import top.aiolife.record.mapper.ITaskMapper;
import top.aiolife.record.mapper.ITaskProjectMapper;
import top.aiolife.record.mapper.ITaskStepMapper;
import top.aiolife.record.pojo.entity.TaskEntity;
import top.aiolife.record.pojo.entity.TaskProjectEntity;
import top.aiolife.record.pojo.entity.TaskStepEntity;
import top.aiolife.record.pojo.query.TaskPageQuery;
import top.aiolife.record.pojo.query.TaskProjectPageQuery;
import top.aiolife.record.pojo.req.TaskCreateReq;
import top.aiolife.record.pojo.req.TaskDeleteReq;
import top.aiolife.record.pojo.req.TaskProjectCreateReq;
import top.aiolife.record.pojo.req.TaskProjectUpdateReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TaskStepReq;
import top.aiolife.record.pojo.req.TaskUpdateReq;
import top.aiolife.record.pojo.vo.TaskProjectVO;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.record.service.ITaskService;

/** 任务与步骤共用任务版本。多次查询组装的卡片必须来自同一个数据库快照。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class TaskServiceImpl implements ITaskService {
    private static final int DONE = 2;
    private final ITaskMapper taskMapper;
    private final ITaskProjectMapper projectMapper;
    private final ITaskStepMapper stepMapper;

    @Override
    public PageResp<TaskVO> tasks(Long userId, TaskPageQuery query) {
        query.validatePagination();
        var page = taskMapper.selectPage(
                new Page<>(query.getPage(), query.getPageSize()),
                tasksOf(userId).orderByDesc(TaskEntity::getCreateTime, TaskEntity::getId));
        return PageResp.of(cards(userId, page.getRecords()), page.getTotal());
    }

    @Override
    public List<TaskVO> watched(Long userId) {
        return cards(
                userId,
                taskMapper.selectList(tasksOf(userId)
                        .eq(TaskEntity::getIsStarred, 1)
                        .ne(TaskEntity::getStatus, DONE)
                        .orderByDesc(TaskEntity::getPriority, TaskEntity::getCreateTime, TaskEntity::getId)));
    }

    @Override
    public TaskVO get(Long userId, Long id) {
        return cards(userId, List.of(find(userId, id))).getFirst();
    }

    private LambdaQueryWrapper<TaskEntity> tasksOf(Long userId) {
        return new LambdaQueryWrapper<TaskEntity>().eq(TaskEntity::getUserId, userId);
    }

    private TaskEntity find(Long userId, Long id) {
        return required(taskMapper.selectOne(tasksOf(userId).eq(TaskEntity::getId, id)), "任务");
    }

    private List<TaskVO> cards(Long userId, List<TaskEntity> tasks) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        var ids = tasks.stream().map(TaskEntity::getId).toList();
        var steps = stepMapper
                .selectList(new LambdaQueryWrapper<TaskStepEntity>()
                        .eq(TaskStepEntity::getUserId, userId)
                        .in(TaskStepEntity::getTaskId, ids)
                        .orderByAsc(TaskStepEntity::getTaskId, TaskStepEntity::getSortOrder, TaskStepEntity::getId))
                .stream()
                .collect(Collectors.groupingBy(
                        TaskStepEntity::getTaskId,
                        Collectors.mapping(TaskConvertor.INSTANCE::step, Collectors.toList())));
        var projects = tasks.stream()
                .map(TaskEntity::getProjectId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> names = projects.isEmpty()
                ? Map.of()
                : projectMapper
                        .selectList(new LambdaQueryWrapper<TaskProjectEntity>()
                                .select(TaskProjectEntity::getId, TaskProjectEntity::getName)
                                .eq(TaskProjectEntity::getUserId, userId)
                                .in(TaskProjectEntity::getId, projects))
                        .stream()
                        .collect(Collectors.toMap(TaskProjectEntity::getId, TaskProjectEntity::getName));
        return tasks.stream()
                .map(task -> {
                    var card = TaskConvertor.INSTANCE.task(task);
                    if (task.getProjectId() != null) {
                        card.setProjectName(names.get(task.getProjectId()));
                    }
                    card.setSteps(steps.getOrDefault(task.getId(), List.of()));
                    return card;
                })
                .toList();
    }

    @Override
    public PageResp<TaskProjectVO> projects(Long userId, TaskProjectPageQuery query) {
        query.validatePagination();
        var page = projectMapper.selectPage(
                new Page<>(query.getPage(), query.getPageSize()),
                new LambdaQueryWrapper<TaskProjectEntity>()
                        .eq(TaskProjectEntity::getUserId, userId)
                        .orderByDesc(TaskProjectEntity::getCreateTime, TaskProjectEntity::getId));
        return PageResp.of(withProgress(userId, page.getRecords()), page.getTotal());
    }

    private List<TaskProjectVO> withProgress(Long userId, List<TaskProjectEntity> projects) {
        if (projects.isEmpty()) {
            return List.of();
        }
        var ids = projects.stream().map(TaskProjectEntity::getId).toList();
        var counts = taskMapper.progress(userId, ids).stream()
                .collect(Collectors.toMap(ITaskMapper.Progress::projectId, Function.identity()));
        return projects.stream()
                .map(project -> {
                    var vo = TaskConvertor.INSTANCE.project(project);
                    var count = counts.get(project.getId());
                    vo.setTotalCount(count == null ? 0 : Math.toIntExact(count.total()));
                    vo.setCompletedCount(count == null ? 0 : Math.toIntExact(count.completed()));
                    return vo;
                })
                .toList();
    }

    @Override
    @Transactional
    public TaskProjectVO createProject(Long userId, TaskProjectCreateReq req) {
        var project = new TaskProjectEntity();
        project.fillCreateCommonField(userId);
        project.setCreateTime(project.getCreateTime().withNano(0));
        project.setUserId(userId);
        project.setVersion(0);
        applyProject(project, req);
        projectMapper.insert(project);
        return withProgress(userId, List.of(project)).getFirst();
    }

    private void applyProject(TaskProjectEntity project, TaskProjectCreateReq req) {
        project.setName(req.getName().strip());
        project.setIcon(req.getIcon());
        project.setColor(req.getColor());
        project.setCoverKey(req.getCoverKey());
    }

    @Override
    @Transactional
    public TaskProjectVO updateProject(Long userId, Long id, TaskProjectUpdateReq req) {
        var project = lockProject(userId, id);
        checkVersion(project.getVersion(), req.getVersion());
        applyProject(project, req);
        project.setVersion(project.getVersion() + 1);
        project.fillUpdateCommonField(userId);
        projectMapper.updateById(project);
        return withProgress(userId, List.of(project)).getFirst();
    }

    @Override
    @Transactional
    public void deleteProject(Long userId, Long id, TaskDeleteReq req) {
        var project = lockProject(userId, id);
        checkVersion(project.getVersion(), req.getVersion());
        var now = LocalDateTime.now();
        taskMapper.detachProject(userId, id, now);
        projectMapper.update(new LambdaUpdateWrapper<TaskProjectEntity>()
                .eq(TaskProjectEntity::getUserId, userId)
                .eq(TaskProjectEntity::getId, id)
                .set(TaskProjectEntity::getIsDeleted, 1)
                .set(TaskProjectEntity::getUpdateTime, now)
                .set(TaskProjectEntity::getUpdateUser, userId)
                .set(TaskProjectEntity::getVersion, req.getVersion() + 1));
    }

    @Override
    @Transactional
    public TaskVO create(Long userId, TaskCreateReq req) {
        if (req.getProjectId() != null) {
            lockProject(userId, req.getProjectId());
        }
        if (req.getSteps().stream().anyMatch(step -> step.getId() != null)) {
            throw invalid("新任务不能引用已有步骤");
        }
        var task = new TaskEntity();
        task.fillCreateCommonField(userId);
        task.setCreateTime(task.getCreateTime().withNano(0));
        task.setUserId(userId);
        task.setVersion(0);
        applyTask(task, req);
        taskMapper.insert(task);
        replaceSteps(task, req.getSteps(), List.of());
        return cards(userId, List.of(task)).getFirst();
    }

    @Override
    @Transactional
    public TaskVO update(Long userId, Long id, TaskUpdateReq req) {
        // 先读归属，再按固定顺序锁两个项目，最后锁任务并重新核对版本和归属。
        var previous = find(userId, id).getProjectId();
        Stream.of(previous, req.getProjectId())
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .forEach(projectId -> lockProject(userId, projectId));
        var task = lockTask(userId, id, req.getVersion());
        if (!Objects.equals(previous, task.getProjectId())) {
            throw conflict();
        }
        applyTask(task, req);
        var current = stepMapper.selectList(new LambdaQueryWrapper<TaskStepEntity>()
                .eq(TaskStepEntity::getUserId, userId)
                .eq(TaskStepEntity::getTaskId, id));
        replaceSteps(task, req.getSteps(), current);
        return persist(task);
    }

    private void applyTask(TaskEntity task, TaskCreateReq req) {
        var start = req.getStartTime();
        var end = req.getEndTime();
        if (start != null && !start.toLocalDate().equals(req.getPlannedDate())) {
            throw invalid("开始时间必须在计划日期当天");
        }
        if (end != null && (start == null || !end.toLocalDate().equals(start.toLocalDate()) || !end.isAfter(start))) {
            throw invalid("结束时间必须在开始时间当天且晚于开始时间");
        }
        task.setProjectId(req.getProjectId());
        task.setTitle(req.getTitle().strip());
        task.setRemark(req.getRemark());
        task.setPriority(req.getPriority());
        task.setIsStarred(req.getIsStarred());
        task.setPlannedDate(req.getPlannedDate());
        task.setStartTime(start);
        task.setEndTime(end);
        task.setDueDate(req.getDueDate());
        task.setCoverKey(req.getCoverKey());
        changeStatus(task, req.getStatus());
    }

    private void changeStatus(TaskEntity task, int status) {
        if (status != DONE) {
            task.setCompletedAt(null);
        } else if (task.getCompletedAt() == null) {
            task.setCompletedAt(LocalDateTime.now().withNano(0));
        }
        task.setStatus(status);
    }

    /** 任务行锁保护步骤集合，保留未改动步骤的 ID 和审计信息。 */
    private void replaceSteps(TaskEntity task, List<TaskStepReq> changes, List<TaskStepEntity> current) {
        var remaining = current.stream().collect(Collectors.toMap(TaskStepEntity::getId, Function.identity()));
        var userId = task.getUserId();
        for (int index = 0; index < changes.size(); index++) {
            var input = changes.get(index);
            var title = input.getTitle().strip();
            boolean creating = input.getId() == null;
            var step = creating ? new TaskStepEntity() : remaining.remove(input.getId());
            if (step == null) {
                throw invalid("步骤不存在、重复或不属于当前任务");
            }
            if (creating) {
                step.fillCreateCommonField(userId);
                step.setUserId(userId);
                step.setTaskId(task.getId());
            } else {
                if (title.equals(step.getTitle())
                        && input.getIsCompleted().equals(step.getIsCompleted())
                        && step.getSortOrder() == index) {
                    continue;
                }
                step.fillUpdateCommonField(userId);
            }
            step.setTitle(title);
            step.setIsCompleted(input.getIsCompleted());
            step.setSortOrder(index);
            if (creating) {
                stepMapper.insert(step);
            } else {
                stepMapper.updateById(step);
            }
        }
        if (!remaining.isEmpty()) {
            stepMapper.update(deleteSteps(task).in(TaskStepEntity::getId, remaining.keySet()));
        }
    }

    @Override
    @Transactional
    public TaskVO state(Long userId, Long id, TaskStateReq req) {
        if ((req.getStepId() == null) != (req.getIsCompleted() == null)) {
            throw invalid("请同时指定步骤和完成状态");
        }
        if (req.getStatus() == null && req.getIsStarred() == null && req.getStepId() == null) {
            throw invalid("请指定要修改的状态");
        }
        var task = lockTask(userId, id, req.getVersion());
        if (req.getStatus() != null) {
            changeStatus(task, req.getStatus());
        }
        if (req.getIsStarred() != null) {
            task.setIsStarred(req.getIsStarred());
        }
        if (req.getStepId() != null) {
            int updated = stepMapper.update(new LambdaUpdateWrapper<TaskStepEntity>()
                    .eq(TaskStepEntity::getUserId, userId)
                    .eq(TaskStepEntity::getTaskId, id)
                    .eq(TaskStepEntity::getId, req.getStepId())
                    .set(TaskStepEntity::getIsCompleted, req.getIsCompleted())
                    .set(TaskStepEntity::getUpdateUser, userId)
                    .set(TaskStepEntity::getUpdateTime, LocalDateTime.now()));
            if (updated != 1) {
                throw invalid("步骤不存在或不属于当前任务");
            }
        }
        return persist(task);
    }

    private TaskVO persist(TaskEntity task) {
        task.fillUpdateCommonField(task.getUserId());
        task.setVersion(task.getVersion() + 1);
        taskMapper.updateById(task);
        return cards(task.getUserId(), List.of(task)).getFirst();
    }

    @Override
    @Transactional
    public void delete(Long userId, Long id, TaskDeleteReq req) {
        var task = lockTask(userId, id, req.getVersion());
        stepMapper.update(deleteSteps(task));
        taskMapper.update(new LambdaUpdateWrapper<TaskEntity>()
                .eq(TaskEntity::getUserId, userId)
                .eq(TaskEntity::getId, id)
                .set(TaskEntity::getIsDeleted, 1)
                .set(TaskEntity::getUpdateTime, LocalDateTime.now())
                .set(TaskEntity::getUpdateUser, userId)
                .set(TaskEntity::getVersion, req.getVersion() + 1));
    }

    private LambdaUpdateWrapper<TaskStepEntity> deleteSteps(TaskEntity task) {
        return new LambdaUpdateWrapper<TaskStepEntity>()
                .eq(TaskStepEntity::getUserId, task.getUserId())
                .eq(TaskStepEntity::getTaskId, task.getId())
                .set(TaskStepEntity::getIsDeleted, 1)
                .set(TaskStepEntity::getUpdateUser, task.getUserId())
                .set(TaskStepEntity::getUpdateTime, LocalDateTime.now());
    }

    private TaskProjectEntity lockProject(Long userId, Long id) {
        return required(projectMapper.lock(userId, id), "项目");
    }

    private TaskEntity lockTask(Long userId, Long id, Integer expectedVersion) {
        var task = required(taskMapper.lock(userId, id), "任务");
        checkVersion(task.getVersion(), expectedVersion);
        return task;
    }

    private void checkVersion(Integer current, Integer expected) {
        if (!current.equals(expected)) {
            throw conflict();
        }
    }

    private <T> T required(T row, String type) {
        if (row == null) {
            throw invalid(type + "不存在或已删除，请重新加载");
        }
        return row;
    }

    private ApiException conflict() {
        return invalid("记录已被修改，请重新加载后再试");
    }

    private ApiException invalid(String message) {
        return new ApiException(ResponseCodeConst.PARAM_FAIL, message);
    }
}
