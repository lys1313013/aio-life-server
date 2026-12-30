package top.aiolife.wardrobe.pojo.query;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import top.aiolife.core.query.PaginationRequest;

@Data
public class WardrobeOutfitQuery implements PaginationRequest {
    @NotNull
    @Min(1)
    private Integer page = 1;

    @NotNull
    @Min(1)
    @Max(MAX_PAGE_SIZE)
    private Integer pageSize = 20;

    @Size(max = 100)
    private String keyword;

    @Positive
    private Long itemId;

    private List<@NotNull @Size(max = 50) String> scene;

    @Size(max = 4)
    private List<@NotNull @Pattern(regexp = "春|夏|秋|冬") String> season;

    @Pattern(regexp = "RATING_DESC|RATING_ASC")
    private String sort;
}
