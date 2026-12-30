package top.aiolife.record.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.record.pojo.entity.ExpenseEntity;
import top.aiolife.record.pojo.req.ExpenseCreateReq;
import top.aiolife.record.pojo.req.ExpenseTagBatchReq;
import top.aiolife.record.pojo.vo.ExpenseTagChangeVO;
import top.aiolife.record.pojo.vo.ExpenseTagSummaryVO;
import top.aiolife.record.pojo.vo.ExpenseTagVO;
import top.aiolife.record.pojo.vo.ExpenseVO;
import top.aiolife.tag.pojo.entity.UserTagEntity;
import top.aiolife.tag.service.UserTagService;

@Service
@RequiredArgsConstructor
public class ExpenseTagService {
    private final UserTagService tags;
    private final IExpenseMapper expenses;

    public void prepareCreate(long uid, List<ExpenseCreateReq> requests) {
        var ids = new LinkedHashSet<Long>();
        for (var request : requests) {
            var selected = UserTagService.ids(request.getTagIds());
            ids.addAll(selected);
            request.setTagIds(selected.stream().map(Object::toString).toList());
        }
        var locked = tags.resolve(uid, ExpenseTagUsage.BUSINESS, List.copyOf(ids), true);
        ensureEnabled(locked, List.of());
    }

    /** 先锁标签再锁支出，保留已停用的原关联，但不能新添加。 */
    public ExpenseEntity prepareUpdate(long uid, ExpenseEntity patch) {
        var ids = UserTagService.ids(patch.getTagIds());
        var locked = tags.resolve(uid, ExpenseTagUsage.BUSINESS, ids, true);
        var current = expenses.lockOwned(uid, patch.getId());
        if (current == null) {
            throw invalid("支出不存在");
        }
        ensureEnabled(locked, current.getTagIds());
        patch.setTagIds(ids.stream().map(Object::toString).toList());
        return current;
    }

    private void ensureEnabled(Map<Long, UserTagEntity> locked, List<String> existing) {
        for (var tag : locked.values()) {
            if (tag.getIsEnabled() != 1 && !existing.contains(tag.getId().toString())) {
                throw invalid("不能新增已停用的标签");
            }
        }
    }

    public void validateFilter(long uid, List<Long> ids) {
        if (tags.resolve(uid, ExpenseTagUsage.BUSINESS, ids, false).size() != ids.size()) {
            throw invalid("筛选标签已失效，请重新选择");
        }
    }

    public void enrich(long uid, List<ExpenseEntity> rows, List<ExpenseVO> views) {
        var catalog = catalog(uid, rows);
        for (int i = 0; i < rows.size(); i++) {
            views.get(i).setTags(brief(rows.get(i), catalog));
        }
    }

    private Map<Long, UserTagEntity> catalog(long uid, List<ExpenseEntity> rows) {
        var ids = rows.stream()
                .flatMap(row -> UserTagService.ids(row.getTagIds()).stream())
                .distinct()
                .toList();
        return tags.resolve(uid, ExpenseTagUsage.BUSINESS, ids, false);
    }

    private List<ExpenseTagVO> brief(ExpenseEntity row, Map<Long, UserTagEntity> catalog) {
        return UserTagService.ids(row.getTagIds()).stream()
                .map(catalog::get)
                .filter(Objects::nonNull)
                .map(t -> new ExpenseTagVO(t.getId(), t.getName(), t.getColor(), t.getIcon(), t.getIsEnabled()))
                .toList();
    }

    @Transactional
    public List<ExpenseTagChangeVO> batch(long uid, ExpenseTagBatchReq request) {
        var ids = UserTagService.ids(request.getTagIds());
        var locked = tags.resolve(uid, ExpenseTagUsage.BUSINESS, ids, true);
        var expenseIds = UserTagService.ids(request.getExpenseIds());
        var rows = expenses.lockBatch(uid, expenseIds);
        if (rows.size() != expenseIds.size()) {
            throw invalid("部分支出不存在，请重新选择");
        }
        var delta = ids.stream().map(Object::toString).toList();
        for (var row : rows) {
            var next = new LinkedHashSet<>(row.getTagIds());
            if ("ADD".equals(request.getAction())) {
                ensureEnabled(locked, row.getTagIds());
                next.addAll(delta);
            } else {
                next.removeAll(delta);
            }
            var result = new ArrayList<>(next);
            if (result.equals(row.getTagIds())) {
                continue;
            }
            var patch = new ExpenseEntity();
            patch.setId(row.getId());
            patch.setUpdateTime(LocalDateTime.now());
            patch.setUpdateUser(uid);
            patch.setTagIds(result);
            if (expenses.updateById(patch) != 1) {
                throw invalid("支出已变化，请重新选择");
            }
            row.setTagIds(result);
        }
        var catalog = catalog(uid, rows);
        return rows.stream()
                .map(row -> new ExpenseTagChangeVO(row.getId(), brief(row, catalog)))
                .toList();
    }

    public List<ExpenseTagSummaryVO> summary(long uid, Integer year) {
        if (year == null) {
            return expenses.tagSummary(uid, null, null);
        }
        if (year < 1 || year > 9999) {
            throw invalid("年份无效");
        }
        var start = LocalDate.of(year, 1, 1);
        return expenses.tagSummary(uid, start, start.plusYears(1));
    }

    private ApiException invalid(String message) {
        return new ApiException(ResponseCodeConst.PARAM_FAIL, message);
    }
}
