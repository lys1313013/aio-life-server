package top.aiolife.household.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.resq.PageResp;
import top.aiolife.household.convertor.HouseholdConvertor;
import top.aiolife.household.mapper.HouseholdItemMapper;
import top.aiolife.household.pojo.entity.HouseholdItemEntity;
import top.aiolife.household.pojo.query.HouseholdQuery;
import top.aiolife.household.pojo.req.HouseholdCreateReq;
import top.aiolife.household.pojo.req.HouseholdItemReq;
import top.aiolife.household.pojo.vo.HouseholdItemVO;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.UserDictDataMapper;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.UserDictDataService;

@Service
@RequiredArgsConstructor
public class HouseholdService {
    private static final String TYPE = DictTypeEnum.HOUSEHOLD_TYPE.getValue();
    private static final AttachmentBizType COVER = AttachmentBizType.HOUSEHOLD_ITEM;
    private final HouseholdItemMapper items;
    private final UserDictDataMapper categories;
    private final UserDictDataService dictionaries;
    private final RecordImageService images;

    /** 历史用品保留停用分类的展示名。 */
    private Map<Long, UserDictDataEntity> labels(long user) {
        return dictionaries.listUserVisibleDictData(user, TYPE, true).stream()
                .collect(Collectors.toMap(UserDictDataEntity::getId, Function.identity()));
    }

    private HouseholdItemVO view(HouseholdItemEntity row, Map<Long, UserDictDataEntity> types) {
        var result = HouseholdConvertor.INSTANCE.toVO(row);
        var expiry = row.getExpiryDate();
        if (row.getStartDate() != null) {
            if (row.getAfterOpenMonths() != null) {
                var opened = row.getStartDate().plusMonths(row.getAfterOpenMonths());
                if (expiry == null || opened.isBefore(expiry)) {
                    expiry = opened;
                }
            }
            if (row.getReplacementDays() != null) {
                result.setReplacementDate(row.getStartDate().plusDays(row.getReplacementDays()));
            }
        }
        result.setEffectiveExpiryDate(expiry);
        var type = types.get(row.getTypeId());
        if (type != null) {
            var parent = types.get(type.getParentId());
            result.setTypeName((parent == null ? "" : parent.getDictLabel() + " / ") + type.getDictLabel());
        }
        return result;
    }

    public PageResp<HouseholdItemVO> page(long user, CommonQuery<HouseholdQuery> request) {
        var types = labels(user);
        var query = new LambdaQueryWrapper<HouseholdItemEntity>()
                .eq(HouseholdItemEntity::getUserId, user)
                .orderByAsc(HouseholdItemEntity::getSortOrder)
                .orderByDesc(HouseholdItemEntity::getId);
        var filter = request.getCondition();
        if (filter != null) {
            query.eq(filter.getStatus() != null, HouseholdItemEntity::getStatus, filter.getStatus());
            if (filter.getTypeId() != null) {
                var ids = types.values().stream()
                        .filter(t -> filter.getTypeId().equals(t.getId())
                                || filter.getTypeId().equals(t.getParentId()))
                        .map(UserDictDataEntity::getId)
                        .toList();
                if (ids.isEmpty()) {
                    return PageResp.of(List.of(), 0);
                }
                query.in(HouseholdItemEntity::getTypeId, ids);
            }
            if (filter.getKeyword() != null && !filter.getKeyword().isBlank()) {
                IlikeQuery.anyOf(
                        query,
                        filter.getKeyword().strip(),
                        HouseholdItemEntity::getName,
                        HouseholdItemEntity::getBrand,
                        HouseholdItemEntity::getSpec,
                        HouseholdItemEntity::getLocation);
            }
        }
        var page = items.selectPage(new Page<>(request.getPage(), request.getPageSize()), query);
        var rows = page.getRecords().stream().map(item -> view(item, types)).toList();
        images.fill(user, COVER, rows, HouseholdItemVO::getId, HouseholdItemVO::setFileId);
        return PageResp.of(rows, page.getTotal());
    }

    public HouseholdItemVO detail(long user, long id) {
        var row = items.selectOne(new LambdaQueryWrapper<HouseholdItemEntity>()
                .eq(HouseholdItemEntity::getUserId, user)
                .eq(HouseholdItemEntity::getId, id));
        if (row == null) {
            throw new IllegalArgumentException("生活用品不存在或无权操作");
        }
        var result = view(row, labels(user));
        images.fill(user, COVER, List.of(result), HouseholdItemVO::getId, HouseholdItemVO::setFileId);
        return result;
    }

    private void validate(long user, HouseholdItemReq form, Long previousType) {
        if (form.getStartDate() != null
                && form.getEndDate() != null
                && form.getEndDate().isBefore(form.getStartDate())) {
            throw new IllegalArgumentException("结束日期不能早于开始使用日期");
        }
        Long type = form.getTypeId();
        if (type != null
                && !Objects.equals(type, previousType)
                && (categories.lockCategory(type) == null
                        || dictionaries.listUserVisibleDictData(user, TYPE).stream()
                                .noneMatch(t -> type.equals(t.getId())))) {
            throw new IllegalArgumentException("请选择有效的生活用品分类");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public List<HouseholdItemVO> create(long user, HouseholdCreateReq form) {
        validate(user, form, null);
        var types = labels(user);
        List<HouseholdItemVO> saved = new ArrayList<>();
        for (int i = 0; i < form.getQuantity(); i++) {
            var row = newItem(user, form);
            String fileId = insert(user, row, form.getFileId());
            var result = view(row, types);
            result.setFileId(fileId);
            saved.addFirst(result);
        }
        return saved;
    }

    public record PurchaseSource(String platform, String orderId, String productId, String itemId, Integer unitIndex) {}

    /** 采集按件写入，复用普通录入的分类校验和封面绑定。 */
    @Transactional(rollbackFor = Exception.class)
    public long createCaptured(long user, HouseholdItemReq form, PurchaseSource source) {
        validate(user, form, null);
        var row = newItem(user, form);
        row.setSourcePlatform(source.platform());
        row.setSourceOrderId(source.orderId());
        row.setSourceProductId(source.productId());
        row.setSourceItemId(source.itemId());
        row.setSourceUnitIndex(source.unitIndex());
        insert(user, row, form.getFileId());
        return row.getId();
    }

    private HouseholdItemEntity newItem(long user, HouseholdItemReq form) {
        var row = new HouseholdItemEntity();
        HouseholdConvertor.INSTANCE.apply(form, row);
        row.setName(form.getName().strip());
        row.setUserId(user);
        row.fillCreateCommonField(user);
        return row;
    }

    private String insert(long user, HouseholdItemEntity row, String fileId) {
        items.insert(row);
        return fileId == null ? null : images.replace(user, COVER, row.getId(), fileId);
    }

    private HouseholdItemEntity owned(long user, long id) {
        var row = items.lockOwned(user, id);
        if (row == null) {
            throw new IllegalArgumentException("生活用品不存在或无权操作");
        }
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public HouseholdItemVO update(long user, long id, HouseholdItemReq form) {
        var row = owned(user, id);
        validate(user, form, row.getTypeId());
        HouseholdConvertor.INSTANCE.apply(form, row);
        row.setName(form.getName().strip());
        row.fillUpdateCommonField(user);
        items.updateById(row);
        var result = view(row, labels(user));
        result.setFileId(images.replace(user, COVER, id, form.getFileId()));
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void remove(long user, long id) {
        var row = owned(user, id);
        images.delete(user, COVER, id);
        row.fillUpdateCommonField(user);
        items.deleteById(row);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<String> move(long userId, ItemMoveReq request) {
        if (request.targetId() == null || request.isPinned() != null) {
            throw new IllegalArgumentException("生活用品须指定目标记录，不支持固定分组");
        }
        return ItemOrder.move(items.lockOrder(userId), request, changes -> items.updateOrder(userId, changes));
    }
}
