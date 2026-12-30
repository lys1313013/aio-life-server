package top.aiolife.record.pojo.query;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 微信读书保留游标分页语义，统一单页条数名称。 */
@Data
public class WereadRecentQuery {
    @Schema(description = "上一批返回的 nextCursor；首次不传")
    private String cursor;

    @NotNull
    @Min(1)
    @Max(20)
    @Schema(description = "每批图书数量，最多 20", defaultValue = "6")
    private Integer pageSize = 6;

    @NotNull
    @Schema(description = "是否查询逐本阅读进度，关闭时书籍 progress 返回 null", defaultValue = "true")
    private Boolean includeProgress = true;
}
