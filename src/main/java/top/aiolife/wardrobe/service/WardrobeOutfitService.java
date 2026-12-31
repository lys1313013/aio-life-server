package top.aiolife.wardrobe.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.wardrobe.mapper.WardrobeItemMapper;
import top.aiolife.wardrobe.mapper.WardrobeOutfitItemMapper;
import top.aiolife.wardrobe.mapper.WardrobeOutfitMapper;
import top.aiolife.wardrobe.pojo.entity.WardrobeOutfitEntity;
import top.aiolife.wardrobe.pojo.entity.WardrobeOutfitItemEntity;
import top.aiolife.wardrobe.pojo.query.WardrobeOutfitQuery;
import top.aiolife.wardrobe.pojo.req.OutfitCreateReq;
import top.aiolife.wardrobe.pojo.req.OutfitItemReq;
import top.aiolife.wardrobe.pojo.req.OutfitUpdateReq;
import top.aiolife.wardrobe.pojo.vo.OutfitItemVO;
import top.aiolife.wardrobe.pojo.vo.OutfitLayoutVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeOutfitPageVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeOutfitVO;

/** 两个画布共用一份有序衣物集合。主表版本保护搭配内容，列表顺序独立维护。 */
@Service
@RequiredArgsConstructor
public class WardrobeOutfitService {
    private final WardrobeOutfitMapper outfits;
    private final WardrobeOutfitItemMapper parts;
    private final WardrobeItemMapper clothing;
    private final IWardrobeItemService items;
    private final ObjectMapper json;

    @Transactional(rollbackFor = Exception.class)
    public List<String> move(long user, ItemMoveReq request) {
        if (request.targetId() == null || request.isPinned() != null) {
            throw new IllegalArgumentException("搭配须指定目标记录，不支持固定分组");
        }
        return ItemOrder.move(outfits.lockOrder(user), request, changes -> outfits.updateOrder(user, changes));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WardrobeOutfitPageVO list(long user, WardrobeOutfitQuery query) {
        query.validatePagination();
        query.setKeyword(clean(query.getKeyword()));
        query.setScene(scenes(query.getScene()));
        int total = Math.toIntExact(outfits.countMatching(user, query));
        List<String> scenes = query.getPage() == 1 ? outfits.scenes(user, query) : null;
        long offset = (query.getPage() - 1L) * query.getPageSize();
        return new WardrobeOutfitPageVO(
                offset >= total ? List.of() : describe(user, outfits.page(user, query, offset)), total, scenes);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WardrobeOutfitVO detail(long user, long id) {
        var row = outfits.selectOne(Wrappers.<WardrobeOutfitEntity>lambdaQuery()
                .eq(WardrobeOutfitEntity::getUserId, user)
                .eq(WardrobeOutfitEntity::getId, id));
        if (row == null) {
            throw new IllegalArgumentException("搭配不存在或无权访问");
        }
        return describe(user, List.of(row)).getFirst();
    }

    private List<WardrobeOutfitItemEntity> details(long user, List<Long> ids) {
        return parts.selectList(Wrappers.<WardrobeOutfitItemEntity>lambdaQuery()
                .eq(WardrobeOutfitItemEntity::getUserId, user)
                .in(WardrobeOutfitItemEntity::getOutfitId, ids)
                .orderByAsc(WardrobeOutfitItemEntity::getSortOrder, WardrobeOutfitItemEntity::getId));
    }

    private List<WardrobeOutfitVO> describe(long user, List<WardrobeOutfitEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        var selected =
                details(user, rows.stream().map(WardrobeOutfitEntity::getId).toList());
        var inventory = items.outfitItems(
                user,
                selected.stream()
                        .map(WardrobeOutfitItemEntity::getItemId)
                        .distinct()
                        .toList());
        var grouped = selected.stream().collect(Collectors.groupingBy(WardrobeOutfitItemEntity::getOutfitId));
        return rows.stream()
                .map(row -> new WardrobeOutfitVO(
                        row.getId(),
                        row.getName(),
                        row.getScene(),
                        row.getSeason(),
                        row.getDisplayMode(),
                        row.getRating(),
                        row.getRemark(),
                        row.getVersion(),
                        row.getSortOrder() > 0,
                        row.getUpdateTime(),
                        grouped.getOrDefault(row.getId(), List.of()).stream()
                                .map(d -> part(d, inventory))
                                .toList()))
                .toList();
    }

    private OutfitItemVO part(WardrobeOutfitItemEntity d, Map<Long, WardrobeItemVO> inventory) {
        var item = inventory.get(d.getItemId());
        if (item == null) {
            throw new IllegalStateException("搭配引用了无效衣物");
        }
        return new OutfitItemVO(
                item,
                json.readValue(d.getFlatLayout(), OutfitLayoutVO.class),
                json.readValue(d.getWearLayout(), OutfitLayoutVO.class));
    }

    @Transactional(rollbackFor = Exception.class)
    public WardrobeOutfitVO create(long user, OutfitCreateReq req) {
        lockSelection(user, req.getItems());
        var row = new WardrobeOutfitEntity();
        row.fillCreateCommonField(user);
        row.setUserId(user);
        row.setName(clean(req.getName()));
        row.setScene(scenes(req.getScene()));
        row.setSeason(seasons(req.getSeason()));
        row.setDisplayMode(Objects.requireNonNullElse(req.getDisplayMode(), "WEAR"));
        row.setRating(Objects.requireNonNullElse(req.getRating(), 0));
        row.setRemark(clean(req.getRemark()));
        row.setVersion(1);
        outfits.insert(row);
        saveSelection(user, row.getId(), req.getItems(), List.of());
        return detail(user, row.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public WardrobeOutfitVO update(long user, long id, OutfitUpdateReq req) {
        if (req.getItems() != null) {
            lockSelection(user, req.getItems());
        }
        var change = Wrappers.<WardrobeOutfitEntity>lambdaUpdate()
                .eq(WardrobeOutfitEntity::getUserId, user)
                .eq(WardrobeOutfitEntity::getId, id)
                .eq(WardrobeOutfitEntity::getVersion, req.getVersion())
                .set(WardrobeOutfitEntity::getVersion, Math.incrementExact(req.getVersion()))
                .set(WardrobeOutfitEntity::getUpdateUser, user)
                .set(WardrobeOutfitEntity::getUpdateTime, LocalDateTime.now())
                .set(req.hasField("name"), WardrobeOutfitEntity::getName, clean(req.getName()))
                .set(req.getDisplayMode() != null, WardrobeOutfitEntity::getDisplayMode, req.getDisplayMode())
                .set(req.getRating() != null, WardrobeOutfitEntity::getRating, req.getRating())
                .set(req.hasField("remark"), WardrobeOutfitEntity::getRemark, clean(req.getRemark()));
        if (req.hasField("scene")) {
            var values = scenes(req.getScene());
            change.set(WardrobeOutfitEntity::getScene, values == null ? null : json.writeValueAsString(values));
        }
        if (req.hasField("season")) {
            var values = seasons(req.getSeason());
            change.set(WardrobeOutfitEntity::getSeason, values == null ? null : json.writeValueAsString(values));
        }
        checkVersion(outfits.update(null, change));
        if (req.getItems() != null) {
            saveSelection(user, id, req.getItems(), details(user, List.of(id)));
        }
        return detail(user, id);
    }

    private static void checkVersion(int changed) {
        if (changed != 1) {
            throw new IllegalArgumentException("搭配已更新或不存在，请重新打开");
        }
    }

    private void lockSelection(long user, List<OutfitItemReq> selection) {
        if (selection == null || selection.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一件衣物");
        }
        var ids = selection.stream()
                .map(OutfitItemReq::itemId)
                .distinct()
                .sorted()
                .toList();
        if (ids.size() != selection.size()) {
            throw new IllegalArgumentException("不能重复添加同一件衣物");
        }
        for (var request : selection) {
            request.flatLayout().validate();
            request.wearLayout().validate();
        }
        if (!ids.equals(clothing.lockOutfitItems(user, ids))) {
            throw new IllegalArgumentException("衣物不存在或无权使用");
        }
    }

    private void saveSelection(
            long user, long id, List<OutfitItemReq> selection, List<WardrobeOutfitItemEntity> existing) {
        var remaining =
                existing.stream().collect(Collectors.toMap(WardrobeOutfitItemEntity::getItemId, Function.identity()));
        for (int i = 0; i < selection.size(); i++) {
            var entry = selection.get(i);
            var d = remaining.remove(entry.itemId());
            if (d == null) {
                d = new WardrobeOutfitItemEntity();
                d.fillCreateCommonField(user);
                d.setUserId(user);
                d.setOutfitId(id);
                d.setItemId(entry.itemId());
            } else {
                if (d.getSortOrder() == i
                        && entry.flatLayout()
                                .equals(json.readValue(
                                        d.getFlatLayout(), entry.flatLayout().getClass()))
                        && entry.wearLayout()
                                .equals(json.readValue(
                                        d.getWearLayout(), entry.wearLayout().getClass()))) {
                    continue;
                }
                d.fillUpdateCommonField(user);
            }
            d.setSortOrder(i);
            d.setFlatLayout(json.writeValueAsString(entry.flatLayout()));
            d.setWearLayout(json.writeValueAsString(entry.wearLayout()));
            if (d.getId() == null) {
                parts.insert(d);
            } else {
                parts.updateById(d);
            }
        }
        if (!remaining.isEmpty()) {
            removeParts(user, id, remaining.keySet().stream().toList());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long user, long id, int version) {
        checkVersion(outfits.update(
                null,
                Wrappers.<WardrobeOutfitEntity>lambdaUpdate()
                        .eq(WardrobeOutfitEntity::getUserId, user)
                        .eq(WardrobeOutfitEntity::getId, id)
                        .eq(WardrobeOutfitEntity::getVersion, version)
                        .set(WardrobeOutfitEntity::getIsDeleted, 1)
                        .set(WardrobeOutfitEntity::getUpdateUser, user)
                        .set(WardrobeOutfitEntity::getUpdateTime, LocalDateTime.now())));
        removeParts(user, id, List.of());
    }

    private void removeParts(long user, long id, List<Long> ids) {
        parts.update(
                null,
                Wrappers.<WardrobeOutfitItemEntity>lambdaUpdate()
                        .eq(WardrobeOutfitItemEntity::getUserId, user)
                        .eq(WardrobeOutfitItemEntity::getOutfitId, id)
                        .in(!ids.isEmpty(), WardrobeOutfitItemEntity::getItemId, ids)
                        .set(WardrobeOutfitItemEntity::getIsDeleted, 1)
                        .set(WardrobeOutfitItemEntity::getUpdateUser, user)
                        .set(WardrobeOutfitItemEntity::getUpdateTime, LocalDateTime.now()));
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static List<String> scenes(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.stream()
                .map(value -> {
                    String label = clean(value);
                    if (label == null || "其他".equals(label) || "全部".equals(label)) {
                        throw new IllegalArgumentException("请填写具体场景，或取消选择");
                    }
                    return label;
                })
                .distinct()
                .toList();
    }

    private static List<String> seasons(List<String> values) {
        return values == null || values.isEmpty()
                ? null
                : values.stream().distinct().toList();
    }
}
