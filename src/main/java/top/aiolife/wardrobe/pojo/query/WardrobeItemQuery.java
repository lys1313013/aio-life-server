package top.aiolife.wardrobe.pojo.query;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import top.aiolife.core.query.PaginationRequest;
import top.aiolife.wardrobe.enums.WardrobeSort;

@Data
public class WardrobeItemQuery implements PaginationRequest {
    @NotNull
    @Min(1)
    @Schema(defaultValue = "1")
    private Integer page = 1;

    @NotNull
    @Min(1)
    @Max(MAX_PAGE_SIZE)
    @Schema(defaultValue = "30")
    private Integer pageSize = 30;

    private Long categoryId;
    private String keyword;

    @Size(max = 4)
    @Schema(description = "重复传入季节，匹配任一季")
    private List<@Pattern(regexp = "春|夏|秋|冬") String> season;

    @Schema(description = "固定到首页的衣物优先，组内按喜爱度或购入价排序，缺失值排最后")
    private WardrobeSort sort;
}
