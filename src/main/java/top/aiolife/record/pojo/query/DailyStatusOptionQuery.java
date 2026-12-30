package top.aiolife.record.pojo.query;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.query.PaginationRequest;

@Getter
@Setter
public class DailyStatusOptionQuery implements PaginationRequest {
    @NotNull
    @Min(1)
    @Schema(description = "页码，从 1 开始", defaultValue = "1")
    private Integer page = 1;

    @NotNull
    @Min(1)
    @Max(200)
    @Schema(description = "每页条数，最多 200", defaultValue = "30")
    private Integer pageSize = 30;
}
