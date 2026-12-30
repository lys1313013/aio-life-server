package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.system.mapper.HomeCardPreferenceMapper;
import top.aiolife.system.pojo.entity.HomeCardPreferenceEntity;
import top.aiolife.system.pojo.vo.HomeCardPreferenceVO;

@Service
@RequiredArgsConstructor
public class HomeCardPreferenceService {
    private final HomeCardPreferenceMapper mapper;
    private final MenuVisualService visuals;

    public List<HomeCardPreferenceVO> get(long userId) {
        Map<String, HomeCardPreferenceEntity> saved = rows(userId);
        var cardVisuals = visuals.get(userId, MenuClient.WEB).cards();
        return IntStream.range(0, HomeCardCatalog.ALL.size())
                .mapToObj(index -> {
                    var definition = HomeCardCatalog.ALL.get(index);
                    var row = saved.get(definition.cardKey());
                    var visual = cardVisuals.getOrDefault(definition.cardKey(), MenuVisualService.DEFAULT);
                    return new HomeCardPreferenceVO(
                            definition.cardKey(),
                            definition.group(),
                            definition.title(),
                            visual.icon(),
                            visual.iconColor(),
                            row == null ? (definition.defaultEnabled() ? 1 : 0) : row.getIsEnabled(),
                            row == null ? index : row.getSortOrder());
                })
                .sorted(Comparator.comparing(HomeCardPreferenceVO::group)
                        .thenComparingInt(HomeCardPreferenceVO::sortOrder))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public List<HomeCardPreferenceVO> toggle(long userId, String key, int isEnabled) {
        HomeCardCatalog.require(key);
        lock(userId);
        var row = getOrCreate(userId, key, rows(userId));
        if (isEnabled != 0 && isEnabled != 1) {
            throw new IllegalArgumentException("isEnabled 只能为 0 或 1");
        }
        row.setIsEnabled(isEnabled);
        persist(userId, row);
        return get(userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<HomeCardPreferenceVO> reorder(long userId, String group, List<String> keys) {
        var expected = HomeCardCatalog.ALL.stream()
                .filter(item -> item.group().equals(group))
                .map(HomeCardCatalog.Definition::cardKey)
                .toList();
        if (expected.isEmpty()
                || keys == null
                || keys.size() != expected.size()
                || !new HashSet<>(keys).equals(new HashSet<>(expected))) {
            throw new IllegalArgumentException("卡片列表已变化或排序不合法，请刷新后重试");
        }
        lock(userId);
        var saved = rows(userId);
        for (int i = 0; i < keys.size(); i++) {
            var row = getOrCreate(userId, keys.get(i), saved);
            row.setSortOrder(i);
            persist(userId, row);
        }
        return get(userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<HomeCardPreferenceVO> reset(long userId) {
        lock(userId);
        var selected = rows(userId);
        mapper.reset(userId);
        // 恢复首页布局只重置展示与排序，通知选择独立保留。
        for (var card : HomeCardCatalog.ALL) {
            var previous = selected.get(card.cardKey());
            if (previous != null && Integer.valueOf(1).equals(previous.getIsReminderEnabled())) {
                var row = getOrCreate(userId, card.cardKey(), Map.of());
                row.setIsReminderEnabled(1);
                persist(userId, row);
            }
        }
        return get(userId);
    }

    public record Overview(String cardKey, String title, int order, boolean selected) {}

    public List<Overview> enabledOverview(long userId) {
        var saved = rows(userId);
        return HomeCardCatalog.ALL.stream()
                .filter(card -> "overview".equals(card.group()))
                .map(card -> getOrCreate(userId, card.cardKey(), saved))
                .filter(row -> Integer.valueOf(1).equals(row.getIsEnabled()))
                .map(row -> new Overview(
                        row.getCardKey(),
                        HomeCardCatalog.require(row.getCardKey()).title(),
                        row.getSortOrder(),
                        Integer.valueOf(1).equals(row.getIsReminderEnabled())))
                .sorted(Comparator.comparingInt(Overview::order))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void setReminder(long userId, String key, int enabled) {
        if (!"overview".equals(HomeCardCatalog.require(key).group()) || (enabled != 0 && enabled != 1)) {
            throw new IllegalArgumentException("首页提醒设置无效");
        }
        lock(userId);
        var row = getOrCreate(userId, key, rows(userId));
        if (!Integer.valueOf(1).equals(row.getIsEnabled())) {
            throw new IllegalArgumentException("卡片已隐藏，请刷新后重试");
        }
        row.setIsReminderEnabled(enabled);
        persist(userId, row);
    }

    private void lock(long userId) {
        if (mapper.lockUser(userId) == null) {
            throw new IllegalArgumentException("用户不存在");
        }
    }

    private Map<String, HomeCardPreferenceEntity> rows(long userId) {
        return mapper
                .selectList(new LambdaQueryWrapper<HomeCardPreferenceEntity>()
                        .eq(HomeCardPreferenceEntity::getUserId, userId))
                .stream()
                .collect(Collectors.toMap(HomeCardPreferenceEntity::getCardKey, Function.identity()));
    }

    private HomeCardPreferenceEntity getOrCreate(long userId, String key, Map<String, HomeCardPreferenceEntity> saved) {
        if (saved.containsKey(key)) {
            return saved.get(key);
        }
        var definition = HomeCardCatalog.require(key);
        var row = new HomeCardPreferenceEntity();
        row.setUserId(userId);
        row.setCardKey(key);
        row.setIsEnabled(definition.defaultEnabled() ? 1 : 0);
        row.setSortOrder(HomeCardCatalog.ALL.indexOf(definition));
        return row;
    }

    private void persist(long userId, HomeCardPreferenceEntity row) {
        if (row.getId() == null) {
            row.fillCreateCommonField(userId);
            mapper.insert(row);
        } else {
            row.fillUpdateCommonField(userId);
            mapper.updateById(row);
        }
    }
}
