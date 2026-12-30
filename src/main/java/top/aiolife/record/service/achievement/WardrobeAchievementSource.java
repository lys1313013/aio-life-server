package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.core.constant.ItemRating;
import top.aiolife.record.mapper.WardrobeAchievementMapper;

/** 151–159。记录件数可按录入时间回算，后补的属性没有变更历史，按首次授予日纪念。 */
@Component
@RequiredArgsConstructor
public class WardrobeAchievementSource implements AchievementSource {
    private final WardrobeAchievementMapper mapper;

    @Override
    public String requiredMenu() {
        return "/wardrobe";
    }

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var tally = new AchievementTally();
        var categories = new HashSet<Long>();
        var colors = new HashSet<String>();
        var seasons = new HashSet<String>();
        int total = 0;
        int photos = 0;
        int favorites = 0;
        boolean cherished = false;
        tally.observe(null, 0, "151", "152", "153");
        for (var item : mapper.garments(userId, today)) {
            tally.observe(item.getDay(), ++total, "151", "152", "153");
            if (item.getCategoryId() != null) {
                categories.add(item.getCategoryId());
            }
            if (item.getColor() != null && !item.getColor().isBlank()) {
                colors.add(item.getColor().strip());
            }
            if (item.getSeason() != null) {
                seasons.addAll(item.getSeason());
            }
            photos += item.getPhotographed();
            if (item.getRating() == ItemRating.MAX) {
                favorites++;
                if ("1".equals(item.getStatus())
                        && item.getPurchaseDate() != null
                        && !item.getPurchaseDate().plusYears(3).isAfter(today)) {
                    cherished = true;
                }
            }
        }
        tally.observe(null, categories.size(), "154");
        tally.observe(null, colors.size(), "155");
        tally.observe(null, seasons.size(), "156");
        tally.observe(null, photos, "157");
        tally.observe(null, favorites, "158");
        tally.observe(null, cherished ? 1 : 0, "159");
        return tally.result();
    }
}
