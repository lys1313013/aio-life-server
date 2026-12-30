package top.aiolife.wardrobe.pojo.vo;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import lombok.Data;
import tools.jackson.databind.annotation.JsonSerialize;
import top.aiolife.core.json.CountSerializer;

@Data
public class WardrobeItemPageVO {
    private List<WardrobeItemVO> items;
    /** 第一页返回当前账号已使用的可见分类 ID，不受筛选限制，后续页为 null。 */
    private List<Long> usedCategoryIds;

    @JsonSerialize(using = CountSerializer.class)
    private Long total;

    private BigDecimal totalValue;
    /** 分类和关键词范围内各季件数，不受当前选中季节限制。 */
    private Map<String, Integer> seasonCount;
}
