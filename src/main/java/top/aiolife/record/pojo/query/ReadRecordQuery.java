package top.aiolife.record.pojo.query;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Data;
import top.aiolife.core.query.PaginationRequest;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

@Data
public class ReadRecordQuery implements PaginationRequest {
    private String title;
    private Long rankingListId;
    private Integer type;

    @Schema(description = "状态集合，重复键传递；省略或空集合表示全部状态。首页使用 in_progress、not_started、completed。")
    private List<ProgressStatusEnum> statuses;

    @Schema(description = "首页排序，优先于 inProgressFirst。在读按最近阅读时迹、想读按添加时间、读过按读完日期倒序。")
    private Boolean homeOrder;

    /** 时迹关联选择时，优先展示在读记录。 */
    private Boolean inProgressFirst;

    @NotNull
    @Min(1)
    @Schema(description = "页码，从 1 开始", defaultValue = "1")
    private Integer page = 1;

    @NotNull
    @Min(1)
    @Max(MAX_PAGE_SIZE)
    @Schema(description = "每页条数，最多 200", defaultValue = "10")
    private Integer pageSize = 10;
}
