package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.mybatis.QueryLimit;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.util.SysUtil;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.UserDictDataMapper;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.req.UserDictDataAdminUpdateReq;
import top.aiolife.record.pojo.req.UserDictDataUpdateReq;
import top.aiolife.record.pojo.vo.UserDictDataSortVO;
import top.aiolife.record.service.UserDictDataCache;
import top.aiolife.record.service.UserDictDataService;

/**
 * 用户字典数据服务实现类
 *
 * @author Lys
 */
@Service
@RequiredArgsConstructor
public class UserDictDataServiceImpl extends ServiceImpl<UserDictDataMapper, UserDictDataEntity>
        implements UserDictDataService {

    private static final JsonMapper DICT_JSON = JsonMapper.builder().build();
    private static final String MINUTES = "measureInMinutes";

    private final UserDictDataCache dictDataCache;
    private final DistributedLockExecutor locks;

    @Override
    @Transactional
    public void requireExerciseTypes(long userId, List<Long> typeIds) {
        if (typeIds.isEmpty()) {
            return;
        }
        if (typeIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new IllegalArgumentException("请选择有效的二级运动类型");
        }
        var ids = typeIds.stream().distinct().sorted().toList();
        var types = baseMapper.lockExerciseTypes(userId, ids);
        var categories = new TreeSet<>(ids);
        for (var type : types) {
            categories.add(type.getParentId());
        }
        if (types.size() != ids.size() || baseMapper.countDisabledCategories(userId, List.copyOf(categories)) != 0) {
            throw new IllegalArgumentException("请选择已启用的二级运动类型");
        }
    }

    @Override
    @Transactional
    public void requireExpensePayments(long userId, List<Long> payTypeIds) {
        if (payTypeIds.isEmpty() || payTypeIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new IllegalArgumentException("请选择支付方式");
        }
        var ids = payTypeIds.stream().distinct().sorted().toList();
        if (baseMapper.lockPaymentIds(userId, ids).size() != ids.size()
                || baseMapper.countDisabledCategories(userId, ids) > 0) {
            throw new IllegalArgumentException("支付方式不存在、已停用或不属于当前用户");
        }
    }

    private static boolean isPayment(String type) {
        return DictTypeEnum.PAY_TYPE.getValue().equals(type);
    }

    private void requirePaymentUnused(UserDictDataEntity target) {
        if (isPayment(target.getDictType()) && baseMapper.hasExpensePaymentReferences(target.getId())) {
            throw new IllegalArgumentException("该支付方式已被支出引用，不能删除或更改类型，可改为停用");
        }
    }

    @Override
    public List<UserDictDataEntity> listUserVisibleDictData(Long userId, String dictType) {
        return listUserVisibleDictData(userId, dictType, false);
    }

    @Override
    public List<UserDictDataEntity> listUserVisibleDictData(Long userId, String dictType, boolean includeDisabled) {
        // 1. 查询所有公共分类（user_id 为空，未删除）
        List<UserDictDataEntity> publicCategories = dictDataCache.list(null, dictType);

        // 2. 缓存包含停用项的原始记录，两种展示模式使用同一份数据，避免状态互相污染。
        List<UserDictDataEntity> userRecords = dictDataCache.list(userId, dictType);

        // 构建覆盖 Map: templateId -> CategoryOverride
        Map<Long, UserDictDataEntity> overrideMap = userRecords.stream()
                .filter(record -> record.getTemplateId() != null)
                .collect(Collectors.toMap(
                        UserDictDataEntity::getTemplateId, record -> record, (existing, replacement) -> replacement));

        List<UserDictDataEntity> result = new ArrayList<>();

        // 3. 处理公共分类
        for (UserDictDataEntity publicCategory : publicCategories) {
            UserDictDataEntity overrideRecord = overrideMap.get(publicCategory.getId());

            if (overrideRecord != null) {
                // 业务页（includeDisabled=false）：如果覆盖记录标记为停用，则隐藏该公共分类。
                Integer enabled = overrideRecord.getIsEnabled() != null
                        ? overrideRecord.getIsEnabled()
                        : publicCategory.getIsEnabled();
                if (!includeDisabled && isDisabled(enabled)) {
                    continue;
                }
                // 应用覆盖属性
                UserDictDataEntity merged = new UserDictDataEntity();
                merged.setId(publicCategory.getId()); // 返回给前端的 ID 仍是公共分类 ID，便于前端统一更新
                merged.setUserId(userId);
                merged.setTemplateId(publicCategory.getId());
                merged.setParentId(publicCategory.getParentId());
                merged.setDictType(publicCategory.getDictType());
                boolean readonly = Integer.valueOf(1).equals(publicCategory.getIsReadonly());

                merged.setDictLabel(
                        (!readonly && overrideRecord.getDictLabel() != null)
                                ? overrideRecord.getDictLabel()
                                : publicCategory.getDictLabel());
                merged.setDictValue(
                        (!readonly && overrideRecord.getDictValue() != null)
                                ? overrideRecord.getDictValue()
                                : publicCategory.getDictValue());
                merged.setColor(
                        (!readonly && overrideRecord.getColor() != null)
                                ? overrideRecord.getColor()
                                : publicCategory.getColor());
                merged.setIcon(
                        (!readonly && overrideRecord.getIcon() != null)
                                ? overrideRecord.getIcon()
                                : publicCategory.getIcon());
                merged.setExtraData(mergedExtraData(publicCategory, overrideRecord, readonly));
                merged.setSortOrder(
                        (!readonly && overrideRecord.getSortOrder() != null)
                                ? overrideRecord.getSortOrder()
                                : publicCategory.getSortOrder());
                // 保留真实状态：覆盖记录的 isEnabled 优先；管理页需要看到停用项
                merged.setIsEnabled(enabled);
                merged.setRemark(
                        !readonly && overrideRecord.getRemark() != null
                                ? overrideRecord.getRemark()
                                : publicCategory.getRemark());
                merged.setIsDefault(
                        !readonly && overrideRecord.getIsDefault() != null
                                ? overrideRecord.getIsDefault()
                                : publicCategory.getIsDefault());
                merged.setIsReadonly(publicCategory.getIsReadonly());
                result.add(merged);
            } else {
                // 没有覆盖记录
                if (!includeDisabled && isDisabled(publicCategory.getIsEnabled())) {
                    continue;
                }
                // 原样展示公共分类
                result.add(publicCategory);
            }
        }

        // 4. 添加用户纯原创的私有分类；NULL 未显式停用，按启用处理。
        List<UserDictDataEntity> privateCategories = userRecords.stream()
                .filter(record ->
                        record.getTemplateId() == null && (includeDisabled || !isDisabled(record.getIsEnabled())))
                .collect(Collectors.toList());
        result.addAll(privateCategories);

        if (!includeDisabled && DictTypeEnum.supportsChildren(dictType)) {
            Set<Long> roots = result.stream()
                    .filter(row -> row.getParentId() == null)
                    .map(UserDictDataEntity::getId)
                    .collect(Collectors.toSet());
            result.removeIf(row -> row.getParentId() != null && !roots.contains(row.getParentId()));
        }

        // 5. 以 ID 打破相同 sort 的并列，确保内存分页在缓存返回顺序变化时仍稳定。
        result.sort(Comparator.comparing(UserDictDataEntity::getSortOrder, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(UserDictDataEntity::getId, Comparator.nullsLast(Long::compareTo)));

        return result;
    }

    /** 运动类型单独继承分钟计量设置，其他属性仍遵守原有只读和个人覆盖规则。 */
    private String mergedExtraData(UserDictDataEntity preset, UserDictDataEntity override, boolean readonly) {
        String base = preset.getExtraData();
        String personal = override.getExtraData();
        if (personal == null) {
            return base;
        }
        String visible = readonly ? base : personal;
        if (!DictTypeEnum.EXERCISE_TYPE.getValue().equals(preset.getDictType())) {
            return visible;
        }

        var own = DICT_JSON.readTree(personal);
        var minutes = own.path(MINUTES);
        if (readonly) {
            if (!minutes.isBoolean()) {
                return base;
            }
            var options = base == null ? DICT_JSON.createObjectNode() : DICT_JSON.readTree(base);
            if (options instanceof ObjectNode object) {
                return object.put(MINUTES, minutes.booleanValue()).toString();
            }
        } else if (base != null && own instanceof ObjectNode object) {
            var defaults = DICT_JSON.readTree(base);
            var inherited = defaults.path(MINUTES);
            if (!minutes.isBoolean() && inherited.isBoolean()) {
                object.put(MINUTES, inherited.booleanValue());
            }
            if (!object.has("aliases") && defaults.path("aliases").isArray()) {
                object.set("aliases", defaults.path("aliases"));
            }
            return object.toString();
        }
        return visible;
    }

    private boolean readonlyMinutes(String extraData) {
        var patch = extraData == null ? null : DICT_JSON.readTree(extraData);
        if (patch == null || patch.size() != 1 || !patch.path(MINUTES).isBoolean()) {
            throw new IllegalArgumentException("只读运动分类的扩展配置仅允许设置按分钟计量开关");
        }
        return patch.path(MINUTES).booleanValue();
    }

    @Override
    public PageResp<UserDictDataEntity> pageVisibleDictData(
            long userId, String dictType, String dictLabel, Long parentId, Integer isEnabled, int page, int pageSize) {
        // 管控页需要看到所有记录（含已停用），方便用户改回启用或删除
        List<UserDictDataEntity> dataList = listUserVisibleDictData(userId, dictType, true);

        if (parentId != null || DictTypeEnum.supportsChildren(dictType)) {
            dataList = dataList.stream()
                    .filter(row -> Objects.equals(parentId, row.getParentId()))
                    .toList();
        }
        if (SysUtil.isNotEmpty(dictLabel) || isEnabled != null) {
            dataList = dataList.stream()
                    .filter(item -> {
                        boolean match = true;
                        if (SysUtil.isNotEmpty(dictLabel)) {
                            match = item.getDictLabel() != null
                                    && item.getDictLabel().contains(dictLabel);
                        }
                        if (match && isEnabled != null) {
                            match = isEnabled.equals(item.getIsEnabled());
                        }
                        return match;
                    })
                    .toList();
        }

        int total = dataList.size();
        long offset = ((long) page - 1) * pageSize;
        List<UserDictDataEntity> pageList = new ArrayList<>();
        if (offset < total) {
            int fromIndex = Math.toIntExact(offset);
            int toIndex = (int) Math.min(offset + pageSize, total);
            pageList = dataList.subList(fromIndex, toIndex);
        }
        return PageResp.of(pageList, (long) total);
    }

    @Override
    public UserDictDataEntity getAccessibleById(long userId, long id) {
        return this.getOne(new LambdaQueryWrapper<UserDictDataEntity>()
                .eq(UserDictDataEntity::getId, id)
                .and(w -> w.eq(UserDictDataEntity::getUserId, userId).or().isNull(UserDictDataEntity::getUserId)));
    }

    @Override
    public PageResp<UserDictDataEntity> pageBaseDictData(
            String dictType, String dictLabel, Long parentId, Integer isEnabled, int page, int pageSize) {
        LambdaQueryWrapper<UserDictDataEntity> wrapper = new LambdaQueryWrapper<>();
        // 强制只能查询基础值（user_id 为空）
        wrapper.isNull(UserDictDataEntity::getUserId);
        wrapper.isNull(parentId == null && DictTypeEnum.supportsChildren(dictType), UserDictDataEntity::getParentId);
        wrapper.eq(parentId != null, UserDictDataEntity::getParentId, parentId);
        wrapper.eq(SysUtil.isNotEmpty(dictType), UserDictDataEntity::getDictType, dictType);
        IlikeQuery.anyOf(wrapper, SysUtil.isNotEmpty(dictLabel), dictLabel, UserDictDataEntity::getDictLabel);
        wrapper.eq(isEnabled != null, UserDictDataEntity::getIsEnabled, isEnabled);
        wrapper.orderByAsc(
                UserDictDataEntity::getDictType, UserDictDataEntity::getSortOrder, UserDictDataEntity::getId);
        var result = this.page(new Page<>(page, pageSize), wrapper);
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    /** NULL 表示继承基础值，未显式停用即视为启用。 */
    private static boolean isDisabled(Integer isEnabled) {
        return Integer.valueOf(0).equals(isEnabled);
    }

    private void rejectBankTag(String type) {
        if ("bank_card_tag".equals(type)) {
            throw new IllegalArgumentException("请在银行卡页面管理标签");
        }
    }

    private static boolean isExercise(String type) {
        return DictTypeEnum.EXERCISE_TYPE.getValue().equals(type);
    }

    private void validateExerciseOptions(UserDictDataEntity row, String options) {
        if (options == null || !isExercise(row.getDictType())) {
            return;
        }
        var data = DICT_JSON.readTree(options);
        if (!data.has(MINUTES)) {
            return;
        }
        if (row.getParentId() == null && row.getTemplateId() == null) {
            throw new IllegalArgumentException("只有二级运动类型可以设置按分钟计量");
        }
        if (!data.path(MINUTES).isBoolean()) {
            throw new IllegalArgumentException("按分钟计量必须为布尔值");
        }
    }

    private static boolean isLedgerType(String type) {
        return DictTypeEnum.EXP_TYPE.getValue().equals(type)
                || DictTypeEnum.INCOME_TYPE.getValue().equals(type);
    }

    private void validateNewCategory(UserDictDataEntity row) {
        validateExerciseOptions(row, row.getExtraData());
        if ((DictTypeEnum.supportsChildren(row.getDictType())
                        || isPayment(row.getDictType())
                        || isLedgerType(row.getDictType()))
                && (row.getDictLabel() == null || row.getDictLabel().isBlank())) {
            throw new IllegalArgumentException("请填写分类名称");
        }
        if (row.getParentId() == null) {
            return;
        }
        if (!DictTypeEnum.supportsChildren(row.getDictType())) {
            throw new IllegalArgumentException("该类型仅支持一级分类");
        }
        var parent = baseMapper.lockCategory(row.getParentId());
        if (parent == null
                || parent.getTemplateId() != null
                || parent.getParentId() != null
                || !row.getDictType().equals(parent.getDictType())
                || (parent.getUserId() != null && !parent.getUserId().equals(row.getUserId()))) {
            throw new IllegalArgumentException("请选择同类型的公共或本人一级分类");
        }
    }

    /** 层级在新增时确定，编辑、开关及个人覆盖不改变原分类归属。 */
    private void validateEdit(UserDictDataEntity target, UserDictDataEntity updates, UpdateFields request) {
        if (updates.getDictType() != null
                && !Objects.equals(target.getDictType(), updates.getDictType())
                && (DictTypeEnum.supportsChildren(target.getDictType())
                        || DictTypeEnum.supportsChildren(updates.getDictType()))) {
            throw new IllegalArgumentException("不能更改字典类型");
        }
        validateExerciseOptions(target, updates.getExtraData());
        if (request.hasField("parentId") && !Objects.equals(updates.getParentId(), target.getParentId())) {
            throw new IllegalArgumentException("不能更改上级分类");
        }
        String nextType = updates.getDictType() == null ? target.getDictType() : updates.getDictType();
        if (!Objects.equals(nextType, target.getDictType())) {
            requirePaymentUnused(target);
            if (isPayment(nextType)
                    && (target.getTemplateId() != null
                            || (updates.getDictLabel() == null && target.getDictLabel() == null))) {
                throw new IllegalArgumentException("支付方式须为有名称的基础项");
            }
        }
        if (isLedgerType(nextType)
                && target.getTemplateId() == null
                && (target.getUserId() != null || request instanceof UserDictDataAdminUpdateReq)
                && (request.hasField("dictLabel") || !Objects.equals(nextType, target.getDictType()))) {
            String label = request.hasField("dictLabel") ? updates.getDictLabel() : target.getDictLabel();
            if (label == null || label.isBlank()) {
                throw new IllegalArgumentException("请填写分类名称");
            }
        }
        if (isPayment(nextType)
                && request.hasField("dictLabel")
                && updates.getDictLabel() == null
                && target.getTemplateId() == null
                && (target.getUserId() != null || request instanceof UserDictDataAdminUpdateReq)) {
            throw new IllegalArgumentException("支付方式名称不能为空");
        }
        if (request.hasField("dictLabel")
                && updates.getDictLabel() == null
                && DictTypeEnum.supportsChildren(target.getDictType())
                && (target.getUserId() != null || request instanceof UserDictDataAdminUpdateReq)) {
            throw new IllegalArgumentException("请填写分类名称");
        }
        updates.setParentId(null);
    }

    /** 非空值由实体写入，只有明确提交的 null 才额外 SET。只读模板的可写属性由 savePublicOverride 提取。 */
    private void applyPatch(UserDictDataEntity updates, UpdateFields request, Long owner, boolean statusOnly) {
        var patch = new LambdaUpdateWrapper<UserDictDataEntity>()
                .eq(UserDictDataEntity::getId, updates.getId())
                .eq(owner != null, UserDictDataEntity::getUserId, owner)
                .isNull(owner == null, UserDictDataEntity::getUserId);
        patch.set(
                request.hasField("isEnabled") && updates.getIsEnabled() == null,
                UserDictDataEntity::getIsEnabled,
                null);
        if (!statusOnly) {
            patch.set(
                            request.hasField("dictLabel") && updates.getDictLabel() == null,
                            UserDictDataEntity::getDictLabel,
                            null)
                    .set(
                            request.hasField("dictValue") && updates.getDictValue() == null,
                            UserDictDataEntity::getDictValue,
                            null)
                    .set(request.hasField("color") && updates.getColor() == null, UserDictDataEntity::getColor, null)
                    .set(request.hasField("icon") && updates.getIcon() == null, UserDictDataEntity::getIcon, null)
                    .set(
                            request.hasField("extraData") && updates.getExtraData() == null,
                            UserDictDataEntity::getExtraData,
                            null)
                    .set(
                            request.hasField("remark") && updates.getRemark() == null,
                            UserDictDataEntity::getRemark,
                            null);
        }
        updates.fillUpdateCommonField(owner);
        if (!this.update(updates, patch)) {
            throw new IllegalArgumentException("字典数据不存在或已删除");
        }
    }

    private void checkRemoval(UserDictDataEntity target) {
        requirePaymentUnused(target);
        if (isExercise(target.getDictType())) {
            if (baseMapper.lockCategory(target.getId()) == null || baseMapper.hasExerciseReferences(target.getId())) {
                throw new IllegalArgumentException("运动分类不存在或仍有子分类、运动记录引用，请改为停用");
            }
            return;
        }
        if (DictTypeEnum.supportsChildren(target.getDictType())
                && (baseMapper.lockCategory(target.getId()) == null || baseMapper.hasReferences(target.getId()))) {
            throw new IllegalArgumentException("分类不存在或仍有子分类、生活用品引用");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createDictData(UserDictDataEntity entity, Long userId) {
        rejectBankTag(entity.getDictType());
        entity.setId(null);
        entity.setUserId(userId);
        entity.setTemplateId(null);
        validateNewCategory(entity);
        entity.setIsDeleted(0);
        entity.fillCreateCommonField(userId);

        this.save(entity);
        dictDataCache.evictAfterCommit(userId, entity.getDictType());
    }

    /** 修改支付方式、运动分类或个人覆盖时与新增引用共用基础项行锁。 */
    private UserDictDataEntity mutationTarget(Long id) {
        UserDictDataEntity row = this.getById(id);
        if (row == null || !(isPayment(row.getDictType()) || isExercise(row.getDictType()))) {
            return row;
        }
        if (row.getTemplateId() != null) {
            baseMapper.lockCategory(row.getTemplateId());
        }
        return baseMapper.lockCategory(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDictData(UserDictDataUpdateReq request, Long userId) {
        updateCategory(request, userId, true);
    }

    private void updateCategory(UserDictDataUpdateReq request, Long userId, boolean evict) {
        var updates = RecordApiConvertor.INSTANCE.fromUserDictDataUpdateReq(request);
        Long id = request.getId();
        rejectBankTag(updates.getDictType());
        UserDictDataEntity target = mutationTarget(id);
        if (target == null) {
            throw new IllegalArgumentException("字典数据不存在");
        }
        rejectBankTag(target.getDictType());
        validateEdit(target, updates, request);
        if (target.getUserId() == null) {
            if (updates.getDictType() != null && !Objects.equals(target.getDictType(), updates.getDictType())) {
                throw new IllegalArgumentException("不能更改公共字典类型");
            }
            // 覆盖锁按用户与公共项隔离，避免并发首次覆盖各插入一条记录。
            if (!locks.tryRun(
                    overrideLockKey(userId, id), () -> savePublicOverride(target, updates, userId, request))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "字典正在更新，请稍后重试");
            }
        } else if (target.getUserId().equals(userId)) {
            updates.setUserId(userId);
            updates.setTemplateId(target.getTemplateId());
            applyPatch(updates, request, userId, false);
        } else {
            throw new IllegalArgumentException("无权修改此字典数据");
        }
        if (evict) {
            dictDataCache.evictAfterCommit(userId, target.getDictType(), updates.getDictType());
        }
    }

    /** 事务内读取完整可见顺序，包含停用项。公共预设通过个人覆盖写入，失败时整组回滚。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<UserDictDataSortVO> reSortForUser(
            long userId, String dictType, Long dragId, Long targetId, String position) {
        if (!isExercise(dictType)
                || dragId == null
                || targetId == null
                || dragId.equals(targetId)
                || !("before".equals(position) || "after".equals(position))) {
            throw new IllegalArgumentException("请指定运动分类、目标和移动方向");
        }
        var visible = listUserVisibleDictData(userId, dictType, true);
        var drag = visible.stream()
                .filter(row -> dragId.equals(row.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("分类不存在或无权限"));
        var siblings = visible.stream()
                .filter(row -> Objects.equals(drag.getParentId(), row.getParentId()))
                .toList();
        var target = siblings.stream()
                .filter(row -> targetId.equals(row.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("只能移动到本人可见的同级分类"));
        int from = siblings.indexOf(drag);
        int to = siblings.indexOf(target);
        if (siblings.subList(Math.min(from, to), Math.max(from, to) + 1).stream()
                .anyMatch(row -> Integer.valueOf(1).equals(row.getIsReadonly()))) {
            throw new IllegalArgumentException("不能移动或跨过只读分类");
        }
        var ordered = new ArrayList<>(siblings);
        ordered.remove(from);
        ordered.add(ordered.indexOf(target) + ("after".equals(position) ? 1 : 0), drag);
        var result = new ArrayList<UserDictDataSortVO>();
        // 沿用各位置的原排序值，仅修正重复序号，避免改写无关预设。
        long previous = -1;
        for (int i = 0; i < ordered.size(); i++) {
            var row = ordered.get(i);
            long sort = Math.max(previous + 1, siblings.get(i).getSortOrder());
            if (sort > Integer.MAX_VALUE
                    || (Integer.valueOf(1).equals(row.getIsReadonly()) && sort != row.getSortOrder())) {
                throw new IllegalArgumentException("排序值冲突，请先调整分类序号");
            }
            if (sort != row.getSortOrder()) {
                var change = new UserDictDataUpdateReq();
                change.setId(row.getId());
                change.setSortOrder((int) sort);
                updateCategory(change, userId, false);
            }
            result.add(new UserDictDataSortVO(row.getId(), (int) sort));
            previous = sort;
        }
        dictDataCache.evictAfterCommit(userId, dictType);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDictData(Long id, Long userId) {
        UserDictDataEntity target = mutationTarget(id);
        if (target == null) {
            throw new RuntimeException("字典数据不存在");
        }

        rejectBankTag(target.getDictType());
        if (target.getUserId() == null) {
            // 覆盖锁按用户与公共项隔离，避免并发首次隐藏各插入一条停用记录。
            var hide = new UserDictDataUpdateReq();
            hide.setIsEnabled(0);
            var updates = RecordApiConvertor.INSTANCE.fromUserDictDataUpdateReq(hide);
            if (!locks.tryRun(overrideLockKey(userId, id), () -> savePublicOverride(target, updates, userId, hide))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "字典正在更新，请稍后重试");
            }
        } else if (target.getUserId().equals(userId)) {
            // 目标是当前用户的记录，直接物理删除或逻辑删除（已有 is_deleted 字段，使用 removeById 会触发逻辑删除）
            checkRemoval(target);
            this.removeById(id);
        } else {
            throw new RuntimeException("无权删除此字典数据");
        }
        dictDataCache.evictAfterCommit(userId, target.getDictType());
    }

    /** 覆盖写入只与同一用户、同一公共项冲突，锁粒度取到用户与预设。 */
    private static String overrideLockKey(Long userId, Long templateId) {
        return "record:user-dict:override:" + userId + ":" + templateId;
    }

    /** 持锁期间读取并写入当前用户对公共字典的覆盖记录。 */
    private void savePublicOverride(
            UserDictDataEntity target, UserDictDataEntity updates, Long userId, UserDictDataUpdateReq request) {
        boolean readonly = Integer.valueOf(1).equals(target.getIsReadonly());
        var existing = this.getOne(QueryLimit.rows(
                new LambdaQueryWrapper<UserDictDataEntity>()
                        .eq(UserDictDataEntity::getUserId, userId)
                        .eq(UserDictDataEntity::getTemplateId, target.getId()),
                1));
        if (readonly) {
            updates = new UserDictDataEntity();
            updates.setIsEnabled(request.getIsEnabled());
            if (request.hasField("extraData")
                    && DictTypeEnum.EXERCISE_TYPE.getValue().equals(target.getDictType())) {
                boolean minutes = readonlyMinutes(request.getExtraData());
                var options = existing == null || existing.getExtraData() == null
                        ? DICT_JSON.createObjectNode()
                        : DICT_JSON.readTree(existing.getExtraData());
                if (!(options instanceof ObjectNode object)) {
                    throw new IllegalArgumentException("运动分类扩展配置格式错误");
                }
                updates.setExtraData(object.put(MINUTES, minutes).toString());
            } else if (!request.hasField("isEnabled")) {
                throw new IllegalArgumentException("只读分类只能更改启用状态");
            }
        }
        updates.setUserId(userId);
        updates.setTemplateId(target.getId());
        if (existing != null) {
            updates.setId(existing.getId());
            applyPatch(updates, request, userId, readonly);
        } else {
            updates.setId(null);
            updates.setDictType(target.getDictType());
            // 两列非空，首次创建覆盖时沿用原值，不能让默认 0 覆盖公共排序及默认标志。
            if (updates.getSortOrder() == null) {
                updates.setSortOrder(target.getSortOrder());
            }
            if (updates.getIsDefault() == null) {
                updates.setIsDefault(target.getIsDefault());
            }
            updates.fillCreateCommonField(userId);
            if (baseMapper.insertOverride(updates) != 1) {
                throw new IllegalStateException("保存字典配置失败");
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean createBaseDictData(UserDictDataEntity entity) {
        entity.setUserId(null);
        validateNewCategory(entity);
        entity.fillCreateCommonField(null);
        boolean saved = this.save(entity);
        if (saved) {
            dictDataCache.evictAfterCommit(null, entity.getDictType());
        }
        return saved;
    }

    private void checkBillRules(UserDictDataEntity target) {
        if (DictTypeEnum.EXP_TYPE.getValue().equals(target.getDictType())
                && baseMapper.hasWechatBillRules(target.getId())) {
            throw new IllegalArgumentException("该支出类型仍被微信账单分类规则引用，请先修改或删除规则");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateBaseDictData(Long id, UserDictDataAdminUpdateReq request) {
        var updates = RecordApiConvertor.INSTANCE.fromUserDictDataAdminUpdateReq(request);
        UserDictDataEntity target = baseMapper.lockCategory(id);
        if (target == null || target.getUserId() != null) {
            throw new RuntimeException("只能修改基础值");
        }
        updates.setId(id);
        validateEdit(target, updates, request);
        if (updates.getDictType() != null && !Objects.equals(target.getDictType(), updates.getDictType())) {
            checkBillRules(target);
        }
        applyPatch(updates, request, null, false);
        dictDataCache.evictAfterCommit(null, target.getDictType(), updates.getDictType());
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteBaseDictData(Long id) {
        UserDictDataEntity target = baseMapper.lockCategory(id);
        if (target == null || target.getUserId() != null) {
            throw new RuntimeException("只能删除基础值");
        }
        checkBillRules(target);
        checkRemoval(target);
        boolean deleted = this.removeById(id);
        if (deleted) {
            dictDataCache.evictAfterCommit(null, target.getDictType());
        }
        return deleted;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<UserDictDataSortVO> reSortBaseDictData(String dictType, Long dragId, Long targetId, String position) {
        if (dictType == null || dictType.isBlank()) {
            throw new RuntimeException("字典类型不能为空");
        }
        if (dragId == null || targetId == null) {
            throw new RuntimeException("拖拽记录和目标记录不能为空");
        }
        if (!"before".equals(position) && !"after".equals(position)) {
            throw new RuntimeException("拖拽位置不正确");
        }
        if (dragId.equals(targetId)) {
            return List.of();
        }

        List<UserDictDataEntity> dictDataList = baseMapper.lockPublicOrder(dictType);

        UserDictDataEntity draggedItem = dictDataList.stream()
                .filter(item -> dragId.equals(item.getId()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("被拖拽的字典数据不存在"));
        UserDictDataEntity targetItem = dictDataList.stream()
                .filter(item -> targetId.equals(item.getId()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("目标字典数据不存在"));

        if (!Objects.equals(draggedItem.getParentId(), targetItem.getParentId())) {
            throw new IllegalArgumentException("只能在同一父分类下排序");
        }
        dictDataList = new ArrayList<>(dictDataList);
        dictDataList.removeIf(item -> !Objects.equals(item.getParentId(), targetItem.getParentId()));
        dictDataList.remove(draggedItem);
        int targetIndex = dictDataList.indexOf(targetItem);
        int insertIndex = targetIndex + ("after".equals(position) ? 1 : 0);
        dictDataList.add(insertIndex, draggedItem);

        List<UserDictDataEntity> updates = new ArrayList<>();
        for (int index = 0; index < dictDataList.size(); index++) {
            UserDictDataEntity item = dictDataList.get(index);
            int nextSort = index * 10;
            if (!Objects.equals(item.getSortOrder(), nextSort)) {
                UserDictDataEntity update = new UserDictDataEntity();
                update.setId(item.getId());
                update.setSortOrder(nextSort);
                update.fillUpdateCommonField(null);
                updates.add(update);
            }
            item.setSortOrder(nextSort);
        }

        if (!updates.isEmpty() && !this.updateBatchById(updates)) {
            throw new RuntimeException("字典排序更新失败");
        }

        dictDataCache.evictAfterCommit(null, dictType);
        return dictDataList.stream()
                .map(item -> new UserDictDataSortVO(item.getId(), item.getSortOrder()))
                .toList();
    }
}
