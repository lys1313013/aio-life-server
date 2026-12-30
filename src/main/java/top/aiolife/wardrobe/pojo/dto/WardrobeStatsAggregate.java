package top.aiolife.wardrobe.pojo.dto;

import java.math.BigDecimal;
import java.util.Map;

/** 数据库衣物汇总；数量在响应边界检查后转换为 Integer。 */
public record WardrobeStatsAggregate(
        long totalCount,
        BigDecimal totalValue,
        long springCount,
        long summerCount,
        long autumnCount,
        long winterCount) {
    public Map<String, Integer> seasonCounts() {
        return Map.of(
                "春",
                Math.toIntExact(springCount),
                "夏",
                Math.toIntExact(summerCount),
                "秋",
                Math.toIntExact(autumnCount),
                "冬",
                Math.toIntExact(winterCount));
    }
}
