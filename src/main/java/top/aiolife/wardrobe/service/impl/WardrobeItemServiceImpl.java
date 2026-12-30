package top.aiolife.wardrobe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.wardrobe.mapper.WardrobeCategoryMapper;
import top.aiolife.wardrobe.mapper.WardrobeItemMapper;
import top.aiolife.wardrobe.pojo.entity.WardrobeCategoryEntity;
import top.aiolife.wardrobe.pojo.entity.WardrobeItemEntity;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;
import top.aiolife.wardrobe.pojo.req.WardrobeItemReq;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemPageVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeStatsVO;
import top.aiolife.wardrobe.service.IWardrobeItemService;

/**
 * 衣柜衣物 Service 实现
 */
@Slf4j
@Service
@AllArgsConstructor
public class WardrobeItemServiceImpl extends ServiceImpl<WardrobeItemMapper, WardrobeItemEntity>
        implements IWardrobeItemService {

    private final WardrobeCategoryMapper categoryMapper;
    private final RecordImageService images;

    @Override
    public void discardPhoto(long userId, String fileId) {
        images.discardUnbound(userId, AttachmentBizType.WARDROBE_ITEM, fileId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveItem(Long userId, WardrobeItemReq req) {
        WardrobeItemEntity entity = reqToEntity(req);
        validateCategory(req.getCategoryId(), userId);
        if (req.getName() == null || req.getName().isBlank()) {
            throw new IllegalArgumentException("请输入衣物名称");
        }
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);
        entity.setSeason(normalizeSeason(req.getSeason()));
        this.save(entity);
        images.replace(userId, AttachmentBizType.WARDROBE_ITEM, entity.getId(), req.getFileId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateItem(Long userId, WardrobeItemReq req) {
        WardrobeItemEntity existing = this.getById(req.getId());
        if (existing == null || !userId.equals(existing.getUserId())) {
            throw new RuntimeException("衣物不存在或无权限操作");
        }
        validateCategory(req.getCategoryId(), userId);
        WardrobeItemEntity entity = reqToEntity(req);
        entity.setId(req.getId());
        entity.fillUpdateCommonField(userId);
        entity.setSeason(normalizeSeason(req.getSeason()));
        var update = new LambdaUpdateWrapper<WardrobeItemEntity>()
                .eq(WardrobeItemEntity::getId, req.getId())
                .eq(WardrobeItemEntity::getUserId, userId)
                .set(
                        req.hasField("categoryId") && entity.getCategoryId() == null,
                        WardrobeItemEntity::getCategoryId,
                        null)
                .set(req.hasField("color") && entity.getColor() == null, WardrobeItemEntity::getColor, null)
                .set(req.hasField("brand") && entity.getBrand() == null, WardrobeItemEntity::getBrand, null)
                .set(req.hasField("season") && entity.getSeason() == null, WardrobeItemEntity::getSeason, null)
                .set(
                        req.hasField("purchaseDate") && entity.getPurchaseDate() == null,
                        WardrobeItemEntity::getPurchaseDate,
                        null)
                .set(
                        req.hasField("purchasePrice") && entity.getPurchasePrice() == null,
                        WardrobeItemEntity::getPurchasePrice,
                        null)
                .set(req.hasField("size") && entity.getSize() == null, WardrobeItemEntity::getSize, null)
                .set(req.hasField("remark") && entity.getRemark() == null, WardrobeItemEntity::getRemark, null);
        if (!this.update(entity, update)) {
            throw new IllegalArgumentException("衣物不存在或无权限操作");
        }
        if (req.hasField("fileId")) {
            String before = images.find(userId, AttachmentBizType.WARDROBE_ITEM, entity.getId());
            String after = images.replace(userId, AttachmentBizType.WARDROBE_ITEM, entity.getId(), req.getFileId());
            if (!Objects.equals(before, after)
                    && !baseMapper.lockItemOutfits(userId, entity.getId()).isEmpty()) {
                baseMapper.resetOutfitFrames(userId, entity.getId());
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeItem(Long id, Long userId) {
        if (baseMapper.lockOutfitItems(userId, List.of(id)).isEmpty()) {
            throw new IllegalArgumentException("衣物不存在或无权限操作");
        }
        if (!baseMapper.lockItemOutfits(userId, id).isEmpty()) {
            throw new IllegalArgumentException("这件衣物仍在搭配中，请先替换或移除");
        }
        LambdaQueryWrapper<WardrobeItemEntity> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(WardrobeItemEntity::getId, id);
        queryWrapper.eq(WardrobeItemEntity::getUserId, userId);
        images.delete(userId, AttachmentBizType.WARDROBE_ITEM, id);
        this.remove(queryWrapper);
    }

    @Override
    public WardrobeItemVO getItem(Long id, Long userId) {
        WardrobeItemEntity entity = this.lambdaQuery()
                .eq(WardrobeItemEntity::getId, id)
                .eq(WardrobeItemEntity::getUserId, userId)
                .one();
        if (entity == null) {
            return null;
        }
        entity.setFileId(images.find(userId, AttachmentBizType.WARDROBE_ITEM, id));
        return toVO(entity, getCategoryNameMap(userId));
    }

    @Override
    public Map<Long, WardrobeItemVO> outfitItems(Long userId, List<Long> itemIds) {
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        var rows = lambdaQuery()
                .eq(WardrobeItemEntity::getUserId, userId)
                .in(WardrobeItemEntity::getId, itemIds)
                .list();
        images.fill(
                userId,
                AttachmentBizType.WARDROBE_ITEM,
                rows,
                WardrobeItemEntity::getId,
                WardrobeItemEntity::setFileId);
        var names = getCategoryNameMap(userId);
        return rows.stream().collect(Collectors.toMap(WardrobeItemEntity::getId, row -> toVO(row, names)));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WardrobeItemPageVO listItems(Long userId, WardrobeItemQuery query) {
        query.validatePagination();
        long offset = (query.getPage() - 1L) * query.getPageSize();
        var aggregate = baseMapper.aggregateStats(userId, query);
        var page = new WardrobeItemPageVO();
        if (query.getPage() == 1) {
            page.setUsedCategoryIds(baseMapper.selectUsedCategoryIds(userId));
        }
        page.setTotal(aggregate.totalCount());
        page.setTotalValue(aggregate.totalValue());
        page.setSeasonCount(aggregate.seasonCounts());
        if (offset >= aggregate.totalCount()) {
            page.setItems(List.of());
            return page;
        }
        var list = baseMapper.selectItemsPage(userId, query, offset);
        images.fill(
                userId,
                AttachmentBizType.WARDROBE_ITEM,
                list,
                WardrobeItemEntity::getId,
                WardrobeItemEntity::setFileId);
        var names = getCategoryNameMap(userId);
        page.setItems(list.stream().map(item -> toVO(item, names)).toList());
        return page;
    }

    @Override
    @Transactional(readOnly = true)
    public WardrobeStatsVO getStats(Long userId) {
        var aggregate = baseMapper.aggregateStats(userId, new WardrobeItemQuery());
        WardrobeStatsVO stats = new WardrobeStatsVO();
        stats.setTotalCount(Math.toIntExact(aggregate.totalCount()));

        // 仅合并数据库分类汇总行，保留原来的 Java 名称精确匹配规则。
        Map<String, Integer> categoryCount = new HashMap<>();
        for (var category : baseMapper.aggregateCategoryCounts(userId)) {
            String name = category.categoryName() == null ? "未分类" : category.categoryName();
            categoryCount.merge(name, Math.toIntExact(category.itemCount()), Math::addExact);
        }
        stats.setCategoryCount(categoryCount);
        stats.setSeasonCount(aggregate.seasonCounts());
        stats.setTotalValue(aggregate.totalValue());
        stats.setAvgPurchasePrice(
                aggregate.totalCount() == 0
                        ? BigDecimal.ZERO
                        : aggregate
                                .totalValue()
                                .divide(BigDecimal.valueOf(aggregate.totalCount()), 2, RoundingMode.HALF_UP));
        return stats;
    }

    private WardrobeItemEntity reqToEntity(WardrobeItemReq req) {
        WardrobeItemEntity entity = new WardrobeItemEntity();
        entity.setName(req.getName());
        entity.setIsPinned(req.getIsPinned());
        entity.setRating(req.getRating());
        entity.setStatus(req.getStatus());
        entity.setCategoryId(req.getCategoryId());
        entity.setColor(req.getColor());
        entity.setBrand(req.getBrand());
        entity.setPurchaseDate(req.getPurchaseDate());
        entity.setPurchasePrice(req.getPurchasePrice());
        entity.setFileId(req.getFileId());
        entity.setSize(req.getSize());
        entity.setRemark(req.getRemark());
        return entity;
    }

    private WardrobeItemVO toVO(WardrobeItemEntity entity, Map<Long, String> categoryNameMap) {
        WardrobeItemVO vo = new WardrobeItemVO();
        vo.setId(entity.getId());
        vo.setName(entity.getName());
        vo.setIsPinned(entity.getIsPinned());
        vo.setRating(entity.getRating());
        vo.setStatus(entity.getStatus());
        vo.setCategoryId(entity.getCategoryId());
        vo.setCategoryName(categoryNameMap.get(entity.getCategoryId()));
        vo.setColor(entity.getColor());
        vo.setBrand(entity.getBrand());
        vo.setSeason(entity.getSeason());
        vo.setPurchaseDate(entity.getPurchaseDate());
        vo.setPurchasePrice(entity.getPurchasePrice());
        vo.setFileId(entity.getFileId());
        vo.setSize(entity.getSize());
        vo.setRemark(entity.getRemark());
        vo.setCreateTime(entity.getCreateTime());
        return vo;
    }

    private LambdaQueryWrapper<WardrobeCategoryEntity> visibleCategories(Long userId) {
        return new LambdaQueryWrapper<WardrobeCategoryEntity>()
                .and(w ->
                        w.isNull(WardrobeCategoryEntity::getUserId).or().eq(WardrobeCategoryEntity::getUserId, userId));
    }

    private void validateCategory(Long categoryId, Long userId) {
        if (categoryId == null) {
            return;
        }
        if (!categoryId.equals(categoryMapper.lockVisibleCategory(categoryId, userId))) {
            throw new IllegalArgumentException("分类不存在或无权使用");
        }
    }

    private Map<Long, String> getCategoryNameMap(Long userId) {
        List<WardrobeCategoryEntity> categories = categoryMapper.selectList(visibleCategories(userId));
        return categories.stream()
                .collect(Collectors.toMap(WardrobeCategoryEntity::getId, WardrobeCategoryEntity::getName, (a, b) -> a));
    }

    private List<String> normalizeSeason(List<String> season) {
        if (season == null || season.isEmpty()) {
            return null;
        }
        return season.stream().distinct().toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<String> move(long userId, ItemMoveReq request) {
        return ItemOrder.move(
                baseMapper.lockOrder(userId), request, changes -> baseMapper.updateOrder(userId, changes));
    }
}
