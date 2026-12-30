package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.mybatis.QueryLimit;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.mapper.ITimeTrackerCategoryMapper;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.vo.TimeTrackerCategoryOrderVO;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.TimeTrackerCategoryCache;

/**
 * 时间追踪-分类配置表(TimeTrackerCategory) Service 实现类
 *
 * @author Lys1313013
 * @since 2026-03-07
 */
@Service
@Transactional
@RequiredArgsConstructor
public class TimeTrackerCategoryServiceImpl extends ServiceImpl<ITimeTrackerCategoryMapper, TimeTrackerCategoryEntity>
        implements ITimeTrackerCategoryService {
    private final TimeTrackerCategoryCache categoryCache;

    @Autowired
    private ITimeRecordMapper timeRecordMapper;

    /** 分类规模很小，按主键顺序锁定分类关系，避免并发移动/新增造成第三级或环。 */
    public void lockHierarchy() {
        baseMapper.lockHierarchy();
    }

    /** 覆盖记录的生效父级：继承时跟随模板，否则使用本地父级；null 表示根。 */
    private Long effectiveParentId(TimeTrackerCategoryEntity override, TimeTrackerCategoryEntity template) {
        return Boolean.TRUE.equals(override.getInheritParent()) ? template.getParentId() : override.getParentId();
    }

    /** 基于合并后的树校验，停用节点也参与层级检查。 */
    void validateParent(Long id, Long parentId, List<TimeTrackerCategoryEntity> categories) {
        if (parentId == null) {
            return;
        }
        if (Objects.equals(id, parentId)) {
            throw new IllegalArgumentException("分类不能作为自己的上级");
        }
        var parent = categories.stream()
                .filter(c -> Objects.equals(c.getId(), parentId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("上级分类不存在或无权使用"));
        if (parent.getParentId() != null) {
            throw new IllegalArgumentException("分类最多支持两级，请选择一级分类作为上级");
        }
        if (id != null && categories.stream().anyMatch(c -> Objects.equals(c.getParentId(), id))) {
            throw new IllegalArgumentException("该分类已有子分类，不能移动到其他分类下");
        }
    }

    private void ensureNoChildren(Long id) {
        if (this.count(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                        .eq(TimeTrackerCategoryEntity::getParentId, id))
                > 0) {
            throw new IllegalArgumentException("请先移动或删除子分类");
        }
    }

    private void ensureNoRecords(Long id) {
        if (timeRecordMapper.selectCount(
                        new LambdaQueryWrapper<TimeRecordEntity>().eq(TimeRecordEntity::getCategoryId, id))
                > 0) {
            throw new IllegalArgumentException("该分类已有时迹记录，请停用或隐藏分类");
        }
    }

    @Override
    @Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
    public List<TimeTrackerCategoryEntity> listUserVisibleCategories(Long userId) {
        return listUserCategories(userId).stream()
                .filter(c -> !Objects.equals(c.getIsEnabled(), 0))
                .toList();
    }

    @Override
    @Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
    public List<TimeTrackerCategoryEntity> listUserCategories(Long userId) {
        // 1. 包含停用分类，保留历史记录元数据
        List<TimeTrackerCategoryEntity> publicCategories = categoryCache.list(
                null,
                () -> this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                        .isNull(TimeTrackerCategoryEntity::getUserId)
                        .eq(TimeTrackerCategoryEntity::getIsDeleted, 0)));

        // 2. 查询当前用户的所有记录（包含禁用的，因为需要知道哪些公共分类被隐藏了）
        List<TimeTrackerCategoryEntity> userRecords = categoryCache.list(
                userId,
                () -> this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                        .eq(TimeTrackerCategoryEntity::getUserId, userId)));

        // 构建覆盖 Map: templateId -> CategoryOverride
        Map<Long, TimeTrackerCategoryEntity> overrideMap = userRecords.stream()
                .filter(record -> record.getTemplateId() != null)
                .collect(Collectors.toMap(
                        TimeTrackerCategoryEntity::getTemplateId,
                        record -> record,
                        (existing, replacement) -> replacement));

        List<TimeTrackerCategoryEntity> result = new ArrayList<>();

        // 3. 处理公共分类
        for (TimeTrackerCategoryEntity publicCategory : publicCategories) {
            TimeTrackerCategoryEntity overrideRecord = overrideMap.get(publicCategory.getId());

            if (overrideRecord != null) {
                // 应用个人覆盖属性，公共停用仍优先。
                TimeTrackerCategoryEntity merged = new TimeTrackerCategoryEntity();
                merged.setId(publicCategory.getId());
                merged.setUserId(userId);
                merged.setTemplateId(publicCategory.getId());
                merged.setParentId(effectiveParentId(overrideRecord, publicCategory));
                merged.setInheritParent(overrideRecord.getInheritParent());
                merged.setName(overrideRecord.getName() != null ? overrideRecord.getName() : publicCategory.getName());
                merged.setColor(
                        overrideRecord.getColor() != null ? overrideRecord.getColor() : publicCategory.getColor());
                merged.setIcon(overrideRecord.getIcon() != null ? overrideRecord.getIcon() : publicCategory.getIcon());
                merged.setDescription(
                        overrideRecord.getDescription() != null
                                ? overrideRecord.getDescription()
                                : publicCategory.getDescription());
                merged.setIsTrackTime(
                        overrideRecord.getIsTrackTime() != null
                                ? overrideRecord.getIsTrackTime()
                                : publicCategory.getIsTrackTime());
                merged.setSortOrder(
                        overrideRecord.getSortOrder() != null
                                ? overrideRecord.getSortOrder()
                                : publicCategory.getSortOrder());
                merged.setIsDeleted(0);
                merged.setIsEnabled(
                        Objects.equals(publicCategory.getIsEnabled(), 0)
                                ? 0
                                : valueOrTemplate(overrideRecord.getIsEnabled(), 1));
                result.add(merged);
            } else {
                // 原样展示公共分类
                result.add(publicCategory);
            }
        }

        // 4. 添加用户原创分类（含停用分类）
        List<TimeTrackerCategoryEntity> privateCategories = userRecords.stream()
                .filter(record -> record.getTemplateId() == null && Objects.equals(record.getIsDeleted(), 0))
                .collect(Collectors.toList());
        result.addAll(privateCategories);

        // 父级停用仅影响有效状态，不改写子分类自己的配置，恢复父级即可恢复子级。
        Map<Long, TimeTrackerCategoryEntity> byId =
                result.stream().collect(Collectors.toMap(TimeTrackerCategoryEntity::getId, c -> c));
        for (TimeTrackerCategoryEntity category : result) {
            if (category.getParentId() != null) {
                var parent = byId.get(category.getParentId());
                if (parent == null || Objects.equals(parent.getIsEnabled(), 0)) {
                    category.setIsEnabled(0);
                }
            }
        }
        // 5. 按 sort 升序排列
        result.sort(Comparator.comparing(
                TimeTrackerCategoryEntity::getSortOrder, Comparator.nullsLast(Integer::compareTo)));

        return result;
    }

    @Override
    public List<TimeTrackerCategoryEntity> listUserHiddenCategories(Long userId) {
        // 1. 查询当前用户所有禁用的覆盖记录（isEnabled = 0）
        List<TimeTrackerCategoryEntity> disabledOverrides =
                this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                        .eq(TimeTrackerCategoryEntity::getUserId, userId)
                        .eq(TimeTrackerCategoryEntity::getIsEnabled, 0)
                        .isNotNull(TimeTrackerCategoryEntity::getTemplateId));

        List<TimeTrackerCategoryEntity> hiddenPrivate = this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                .eq(TimeTrackerCategoryEntity::getUserId, userId)
                .eq(TimeTrackerCategoryEntity::getIsEnabled, 0)
                .isNull(TimeTrackerCategoryEntity::getTemplateId));
        if (disabledOverrides.isEmpty()) {
            return hiddenPrivate;
        }

        // 2. 获取对应的公共分类信息
        Set<Long> templateIds = disabledOverrides.stream()
                .map(TimeTrackerCategoryEntity::getTemplateId)
                .collect(Collectors.toSet());

        List<TimeTrackerCategoryEntity> publicCategories = this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                .in(TimeTrackerCategoryEntity::getId, templateIds)
                .isNull(TimeTrackerCategoryEntity::getUserId)
                .eq(TimeTrackerCategoryEntity::getIsDeleted, 0));

        Map<Long, TimeTrackerCategoryEntity> publicMap =
                publicCategories.stream().collect(Collectors.toMap(TimeTrackerCategoryEntity::getId, c -> c));

        // 3. 构建隐藏分类列表
        List<TimeTrackerCategoryEntity> result = new ArrayList<>();
        result.addAll(hiddenPrivate);
        for (TimeTrackerCategoryEntity override : disabledOverrides) {
            TimeTrackerCategoryEntity publicCat = publicMap.get(override.getTemplateId());
            if (publicCat != null) {
                TimeTrackerCategoryEntity hidden = new TimeTrackerCategoryEntity();
                hidden.setId(publicCat.getId());
                hidden.setTemplateId(publicCat.getId());
                hidden.setParentId(effectiveParentId(override, publicCat));
                hidden.setInheritParent(override.getInheritParent());
                hidden.setName(override.getName() != null ? override.getName() : publicCat.getName());
                hidden.setColor(override.getColor() != null ? override.getColor() : publicCat.getColor());
                hidden.setIcon(override.getIcon() != null ? override.getIcon() : publicCat.getIcon());
                hidden.setDescription(
                        override.getDescription() != null ? override.getDescription() : publicCat.getDescription());
                hidden.setIsTrackTime(
                        override.getIsTrackTime() != null ? override.getIsTrackTime() : publicCat.getIsTrackTime());
                hidden.setIsEnabled(0);
                result.add(hidden);
            }
        }

        return result;
    }

    @Override
    public void createCategory(TimeTrackerCategoryEntity category, Long userId) {
        if (category.getParentId() != null) {
            lockHierarchy();
        }
        category.setId(null);
        category.setUserId(userId);
        category.setTemplateId(null);
        category.setInheritParent(false);
        category.fillCreateCommonField(userId);
        if (category.getParentId() != null) {
            validateParent(category.getId(), category.getParentId(), listUserCategories(userId));
        }
        if (category.getSortOrder() == null) {
            category.setSortOrder(nextSort(listUserVisibleCategories(userId), category.getParentId()));
        }
        fillCategoryDefaults(category);

        if (this.save(category)) {
            categoryCache.evictAfterCommit(userId);
        }
    }

    @Override
    public void updateCategory(Long categoryId, TimeTrackerCategoryEntity updates, Long userId) {
        updateCategory(categoryId, updates, userId, null);
    }

    @Override
    public void updateCategory(Long categoryId, TimeTrackerCategoryEntity updates, Long userId, UpdateFields fields) {
        if (updates.isParentIdSpecified() || updates.getInheritParent() != null) {
            lockHierarchy();
        } else {
            baseMapper.lockOrderTargets(userId, List.of(categoryId));
        }
        TimeTrackerCategoryEntity target = this.getById(categoryId);
        if (target == null) {
            throw new RuntimeException("分类不存在");
        }

        if (target.getUserId() != null && !Objects.equals(target.getUserId(), userId)) {
            throw new IllegalArgumentException("无权修改此分类");
        }
        // 对外始终使用公共分类 ID，拒绝绕过合并语义直接修改覆盖记录。
        if (target.getTemplateId() != null) {
            throw new IllegalArgumentException("请使用公共分类ID修改覆盖设置");
        }
        if (Boolean.TRUE.equals(updates.getInheritParent())) {
            if (target.getUserId() != null) {
                throw new IllegalArgumentException("仅公共分类覆盖可以继承父级");
            }
            validateParent(categoryId, target.getParentId(), listUserCategories(userId));
        } else if (updates.isParentIdSpecified()) {
            validateParent(categoryId, updates.getParentId(), listUserCategories(userId));
        }

        boolean changed;
        if (target.getUserId() == null) {
            // 目标是公共分类，生成覆盖记录
            // 先检查是否已经存在覆盖记录
            TimeTrackerCategoryEntity existingOverride = this.getOne(QueryLimit.rows(
                    new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                            .eq(TimeTrackerCategoryEntity::getUserId, userId)
                            .eq(TimeTrackerCategoryEntity::getTemplateId, categoryId),
                    1));

            if (existingOverride == null
                    && !updates.isParentIdSpecified()
                    && updates.getInheritParent() == null
                    && updates.getName() == null
                    && updates.getColor() == null
                    && updates.getIcon() == null
                    && updates.getDescription() == null
                    && updates.getIsTrackTime() == null
                    && updates.getSortOrder() == null
                    && updates.getIsEnabled() == null) {
                // 未修改公共模板时无需新增覆盖，避免把当前排序和开关固化为个人值。
                return;
            }
            if (existingOverride != null) {
                changed = updateOverrideRecord(existingOverride, target, updates, userId, fields);
            } else {
                changed = this.save(buildOverrideRecord(target, updates, userId));
            }
        } else if (target.getUserId().equals(userId)) {
            changed = updateBaseCategory(categoryId, userId, updates, fields);
        } else {
            throw new RuntimeException("无权修改此分类");
        }
        if (!changed && fields != null) {
            throw new IllegalStateException("更新分类失败");
        }
        if (changed) {
            categoryCache.evictAfterCommit(userId);
        }
    }

    /** 私有分类和管理员维护的公共分类都只更新提交项，显式 null 由 wrapper 清空。 */
    private boolean updateBaseCategory(Long id, Long owner, TimeTrackerCategoryEntity updates, UpdateFields fields) {
        var wrapper = new LambdaUpdateWrapper<TimeTrackerCategoryEntity>()
                .eq(TimeTrackerCategoryEntity::getId, id)
                .eq(owner != null, TimeTrackerCategoryEntity::getUserId, owner)
                .isNull(owner == null, TimeTrackerCategoryEntity::getUserId)
                .set(
                        updates.isParentIdSpecified() && updates.getParentId() == null,
                        TimeTrackerCategoryEntity::getParentId,
                        null);
        if (fields != null) {
            wrapper.set(fields.hasField("name") && updates.getName() == null, TimeTrackerCategoryEntity::getName, null)
                    .set(
                            fields.hasField("color") && updates.getColor() == null,
                            TimeTrackerCategoryEntity::getColor,
                            null)
                    .set(fields.hasField("icon") && updates.getIcon() == null, TimeTrackerCategoryEntity::getIcon, null)
                    .set(
                            fields.hasField("description") && updates.getDescription() == null,
                            TimeTrackerCategoryEntity::getDescription,
                            null);
        }
        updates.setId(null);
        updates.setUserId(owner);
        updates.setTemplateId(null);
        updates.setInheritParent(false);
        updates.fillUpdateCommonField(owner);
        return this.update(updates, wrapper);
    }

    /**
     * 创建用户覆盖记录。可空的展示字段只保存变化值，非空业务字段保存当前有效值。
     */
    private TimeTrackerCategoryEntity buildOverrideRecord(
            TimeTrackerCategoryEntity template, TimeTrackerCategoryEntity updates, Long userId) {
        TimeTrackerCategoryEntity override = new TimeTrackerCategoryEntity();
        override.setUserId(userId);
        override.setTemplateId(template.getId());
        boolean inherit = Boolean.TRUE.equals(updates.getInheritParent())
                || (!updates.isParentIdSpecified() && updates.getInheritParent() == null);
        override.setInheritParent(inherit);
        override.setParentId(
                inherit ? null : updates.isParentIdSpecified() ? updates.getParentId() : template.getParentId());
        override.setName(changedValue(updates.getName(), template.getName()));
        override.setColor(changedValue(updates.getColor(), template.getColor()));
        override.setIcon(changedValue(updates.getIcon(), template.getIcon()));
        override.setDescription(changedValue(updates.getDescription(), template.getDescription()));
        override.setIsTrackTime(valueOrTemplate(updates.getIsTrackTime(), template.getIsTrackTime()));
        override.setSortOrder(valueOrTemplate(updates.getSortOrder(), template.getSortOrder()));
        override.setIsEnabled(valueOrTemplate(updates.getIsEnabled(), template.getIsEnabled()));
        override.setCreateUser(userId);
        override.setUpdateUser(userId);
        override.setIsDeleted(0);
        return override;
    }

    /**
     * 只更新请求中出现的字段。非空业务字段直接保存有效值。
     */
    private boolean updateOverrideRecord(
            TimeTrackerCategoryEntity existing,
            TimeTrackerCategoryEntity template,
            TimeTrackerCategoryEntity updates,
            Long userId,
            UpdateFields fields) {
        LambdaUpdateWrapper<TimeTrackerCategoryEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(TimeTrackerCategoryEntity::getId, existing.getId()).eq(TimeTrackerCategoryEntity::getUserId, userId);

        if (Boolean.TRUE.equals(updates.getInheritParent())) {
            wrapper.set(TimeTrackerCategoryEntity::getInheritParent, true);
            wrapper.set(TimeTrackerCategoryEntity::getParentId, null);
        } else if (updates.isParentIdSpecified()) {
            wrapper.set(TimeTrackerCategoryEntity::getInheritParent, false);
            wrapper.set(TimeTrackerCategoryEntity::getParentId, updates.getParentId());
        } else if (Boolean.FALSE.equals(updates.getInheritParent())) {
            wrapper.set(TimeTrackerCategoryEntity::getInheritParent, false);
            wrapper.set(TimeTrackerCategoryEntity::getParentId, effectiveParentId(existing, template));
        }
        if (updates.getName() != null || (fields != null && fields.hasField("name"))) {
            wrapper.set(TimeTrackerCategoryEntity::getName, changedValue(updates.getName(), template.getName()));
        }
        if (updates.getColor() != null || (fields != null && fields.hasField("color"))) {
            wrapper.set(TimeTrackerCategoryEntity::getColor, changedValue(updates.getColor(), template.getColor()));
        }
        if (updates.getIcon() != null || (fields != null && fields.hasField("icon"))) {
            wrapper.set(TimeTrackerCategoryEntity::getIcon, changedValue(updates.getIcon(), template.getIcon()));
        }
        if (updates.getDescription() != null || (fields != null && fields.hasField("description"))) {
            wrapper.set(
                    TimeTrackerCategoryEntity::getDescription,
                    changedValue(updates.getDescription(), template.getDescription()));
        }
        if (updates.getIsTrackTime() != null) {
            wrapper.set(TimeTrackerCategoryEntity::getIsTrackTime, updates.getIsTrackTime());
        }
        if (updates.getSortOrder() != null) {
            wrapper.set(TimeTrackerCategoryEntity::getSortOrder, updates.getSortOrder());
        }
        if (updates.getIsEnabled() != null) {
            wrapper.set(TimeTrackerCategoryEntity::getIsEnabled, updates.getIsEnabled());
        }
        wrapper.set(TimeTrackerCategoryEntity::getUpdateUser, userId);
        wrapper.set(TimeTrackerCategoryEntity::getUpdateTime, LocalDateTime.now());
        wrapper.set(TimeTrackerCategoryEntity::getIsDeleted, 0);
        return this.update(wrapper);
    }

    private <T> T changedValue(T value, T templateValue) {
        return value != null && !Objects.equals(value, templateValue) ? value : null;
    }

    private <T> T valueOrTemplate(T value, T templateValue) {
        return value != null ? value : templateValue;
    }

    @Override
    public void deleteCategory(Long categoryId, Long userId) {
        lockHierarchy();
        TimeTrackerCategoryEntity target = this.getById(categoryId);
        if (target == null) {
            throw new RuntimeException("分类不存在");
        }

        boolean changed;
        if (target.getUserId() == null) {
            // 目标是公共分类，生成隐藏记录
            TimeTrackerCategoryEntity existingOverride = this.getOne(QueryLimit.rows(
                    new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                            .eq(TimeTrackerCategoryEntity::getUserId, userId)
                            .eq(TimeTrackerCategoryEntity::getTemplateId, categoryId),
                    1));

            if (existingOverride != null) {
                // 更新已有覆盖记录的 isEnabled = 0
                TimeTrackerCategoryEntity update = new TimeTrackerCategoryEntity();
                update.setId(existingOverride.getId());
                update.setIsEnabled(0);
                update.fillUpdateCommonField(userId);
                changed = this.updateById(update);
            } else {
                // 插入隐藏记录
                TimeTrackerCategoryEntity hideRecord = new TimeTrackerCategoryEntity();
                hideRecord.setUserId(userId);
                hideRecord.setTemplateId(categoryId);
                hideRecord.setInheritParent(true);
                hideRecord.setName(target.getName());
                hideRecord.setColor(target.getColor());
                hideRecord.setIcon(target.getIcon());
                hideRecord.setCreateUser(userId);
                hideRecord.setUpdateUser(userId);
                hideRecord.setIsEnabled(0);
                changed = this.save(hideRecord);
            }
        } else if (target.getUserId().equals(userId)) {
            ensureNoChildren(categoryId);
            ensureNoRecords(categoryId);
            changed = this.update(new LambdaUpdateWrapper<TimeTrackerCategoryEntity>()
                    .eq(TimeTrackerCategoryEntity::getId, categoryId)
                    .eq(TimeTrackerCategoryEntity::getUserId, userId)
                    .set(TimeTrackerCategoryEntity::getIsDeleted, 1)
                    .set(TimeTrackerCategoryEntity::getUpdateUser, userId)
                    .set(TimeTrackerCategoryEntity::getUpdateTime, LocalDateTime.now()));
            if (!changed) {
                throw new IllegalStateException("分类删除失败，请刷新后重试");
            }
        } else {
            throw new RuntimeException("无权删除此分类");
        }
        if (changed) {
            categoryCache.evictAfterCommit(userId);
        }
    }

    @Override
    public void reSortCategories(List<TimeTrackerCategoryEntity> categories, Long userId) {
        if (categories.isEmpty()) {
            return;
        }
        Map<Long, Integer> requested = new LinkedHashMap<>();
        for (var item : categories) {
            if (item == null || item.getSortOrder() == null) {
                throw new IllegalArgumentException("分类排序值不能为空");
            }
            Long id = item.getTemplateId() != null ? item.getTemplateId() : item.getId();
            if (id == null) {
                throw new IllegalArgumentException("分类ID不能为空");
            }
            requested.put(id, item.getSortOrder());
        }

        Map<Long, TimeTrackerCategoryEntity> targets = new HashMap<>();
        Map<Long, TimeTrackerCategoryEntity> overrides = new HashMap<>();
        for (var row : baseMapper.lockOrderTargets(userId, requested.keySet())) {
            if (row.getTemplateId() == null) {
                targets.put(row.getId(), row);
            } else {
                overrides.put(row.getTemplateId(), row);
            }
        }
        if (!targets.keySet().equals(requested.keySet())) {
            throw new IllegalArgumentException("分类不存在或无权修改，请刷新后重试");
        }

        var changes = new ArrayList<TimeTrackerCategoryOrderVO>();
        var additions = new ArrayList<TimeTrackerCategoryEntity>();
        for (var target : targets.values()) {
            int order = requested.get(target.getId());
            var owned = target.getUserId() == null ? overrides.get(target.getId()) : target;
            if (owned == null) {
                var update = new TimeTrackerCategoryEntity();
                update.setSortOrder(order);
                var override = buildOverrideRecord(target, update, userId);
                override.setId(IdWorker.getId());
                additions.add(override);
            } else if (!Objects.equals(owned.getSortOrder(), order)) {
                changes.add(new TimeTrackerCategoryOrderVO(owned.getId(), order));
            }
        }
        if (changes.isEmpty() && additions.isEmpty()) {
            return;
        }
        var now = LocalDateTime.now();
        if (!changes.isEmpty() && baseMapper.updateOrders(userId, changes, now) != changes.size()) {
            throw new IllegalStateException("分类排序保存失败");
        }
        if (!additions.isEmpty() && baseMapper.insertOrderOverrides(userId, additions, now) != additions.size()) {
            throw new IllegalStateException("分类排序覆盖保存失败");
        }
        categoryCache.evictAfterCommit(userId);
    }

    @Override
    public List<TimeTrackerCategoryEntity> listAllCategories() {
        return this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                .isNull(TimeTrackerCategoryEntity::getUserId)
                .eq(TimeTrackerCategoryEntity::getIsDeleted, 0)
                .orderByAsc(TimeTrackerCategoryEntity::getSortOrder, TimeTrackerCategoryEntity::getId));
    }

    @Override
    public List<TimeTrackerCategoryOrderVO> adminMoveCategory(long id, long targetId, boolean after) {
        if (id == targetId) {
            throw new IllegalArgumentException("请选择不同的目标分类");
        }
        baseMapper.lockPublicCategories();
        var categories = listAllCategories();
        var source = findPublicCategory(categories, id);
        var target = findPublicCategory(categories, targetId);
        if (!Objects.equals(source.getParentId(), target.getParentId())) {
            throw new IllegalArgumentException("只能在同一上级分类下排序");
        }

        var siblings = categories.stream()
                .filter(category -> Objects.equals(category.getParentId(), source.getParentId()))
                .collect(Collectors.toCollection(ArrayList::new));
        siblings.remove(source);
        siblings.add(siblings.indexOf(target) + (after ? 1 : 0), source);

        boolean changed = false;
        var order = new ArrayList<TimeTrackerCategoryOrderVO>(siblings.size());
        for (int index = 0; index < siblings.size(); index++) {
            var sibling = siblings.get(index);
            int sortOrder = index * 10;
            if (!Objects.equals(sibling.getSortOrder(), sortOrder)) {
                var update = new TimeTrackerCategoryEntity();
                update.setId(sibling.getId());
                update.setSortOrder(sortOrder);
                update.fillUpdateCommonField(null);
                if (!this.updateById(update)) {
                    throw new IllegalStateException("公共分类排序保存失败");
                }
                changed = true;
            }
            order.add(new TimeTrackerCategoryOrderVO(sibling.getId(), sortOrder));
        }
        if (changed) {
            categoryCache.evictAfterCommit(null);
        }
        return order;
    }

    private TimeTrackerCategoryEntity findPublicCategory(List<TimeTrackerCategoryEntity> categories, long id) {
        return categories.stream()
                .filter(category -> category.getId() == id)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("公共分类不存在"));
    }

    @Override
    public void adminCreateCategory(TimeTrackerCategoryEntity category) {
        if (category.getParentId() != null) {
            lockHierarchy();
        } else {
            baseMapper.lockPublicCategories();
        }
        category.setId(null);
        category.setUserId(null); // 系统公共预设
        category.setTemplateId(null);
        category.setInheritParent(false);
        category.fillCreateCommonField(null);
        validateParent(null, category.getParentId(), listAllCategories());
        if (category.getParentId() != null) {
            validatePublicParentChange(null, category.getParentId());
        }
        if (category.getSortOrder() == null) {
            category.setSortOrder(nextSort(listAllCategories(), category.getParentId()));
        }
        fillCategoryDefaults(category);
        if (this.save(category)) {
            categoryCache.evictAfterCommit(null);
        }
    }

    private int nextSort(List<TimeTrackerCategoryEntity> categories, Long parentId) {
        return categories.stream()
                .filter(c -> Objects.equals(c.getParentId(), parentId))
                .map(TimeTrackerCategoryEntity::getSortOrder)
                .filter(Objects::nonNull)
                .max(Integer::compareTo)
                .map(maxSort -> maxSort + 10)
                .orElse(0);
    }

    private void fillCategoryDefaults(TimeTrackerCategoryEntity category) {
        if (category.getIsTrackTime() == null) {
            category.setIsTrackTime(0);
        }
        if (category.getIsEnabled() == null) {
            category.setIsEnabled(1);
        }
    }

    /** 公共分类新增子级或移动时，也不能破坏个人覆盖后的两级结构。 */
    private void validatePublicParentChange(Long categoryId, Long desiredParent) {
        var owners = this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                        .isNotNull(TimeTrackerCategoryEntity::getUserId))
                .stream()
                .map(TimeTrackerCategoryEntity::getUserId)
                .collect(Collectors.toSet());
        for (Long owner : owners) {
            if (categoryId != null) {
                var overrides = this.list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                        .eq(TimeTrackerCategoryEntity::getUserId, owner)
                        .eq(TimeTrackerCategoryEntity::getTemplateId, categoryId));
                if (overrides.stream().anyMatch(c -> !Boolean.TRUE.equals(c.getInheritParent()))) {
                    continue;
                }
            }
            validateParent(categoryId, desiredParent, listUserCategories(owner));
        }
    }

    @Override
    public void adminUpdateCategory(Long categoryId, TimeTrackerCategoryEntity updates) {
        adminUpdateCategory(categoryId, updates, null);
    }

    @Override
    public void adminUpdateCategory(Long categoryId, TimeTrackerCategoryEntity updates, UpdateFields fields) {
        if (updates.isParentIdSpecified()) {
            lockHierarchy();
        }
        TimeTrackerCategoryEntity target = this.getById(categoryId);
        if (target == null || target.getUserId() != null) {
            throw new RuntimeException("只能更新公共分类");
        }
        if (updates.isParentIdSpecified() && !Objects.equals(updates.getParentId(), target.getParentId())) {
            validateParent(categoryId, updates.getParentId(), listAllCategories());
            validatePublicParentChange(categoryId, updates.getParentId());
        }
        boolean changed = updateBaseCategory(categoryId, null, updates, fields);
        if (!changed && fields != null) {
            throw new IllegalStateException("更新公共分类失败");
        }
        if (changed) {
            categoryCache.evictAfterCommit(null);
        }
    }

    @Override
    public void adminDeleteCategory(Long categoryId) {
        lockHierarchy();
        TimeTrackerCategoryEntity target = this.getById(categoryId);
        if (target == null || target.getUserId() != null) {
            throw new RuntimeException("只能删除公共分类");
        }

        ensureNoChildren(categoryId);
        ensureNoRecords(categoryId);
        // 删除公共分类
        boolean changed = this.removeById(categoryId);

        // （可选）同时删除所有用户的相关覆盖记录
        this.remove(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                .eq(TimeTrackerCategoryEntity::getTemplateId, categoryId));
        if (changed) {
            categoryCache.evictAfterCommit(null);
        }
    }
}
