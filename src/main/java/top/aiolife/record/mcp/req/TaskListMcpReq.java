package top.aiolife.record.mcp.req;

import dev.langchain4j.model.output.structured.Description;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 项目和任务共用的分页参数。 */
@Data
public class TaskListMcpReq {
    @Min(1)
    @Description("页码，从 1 开始")
    @Schema(defaultValue = "1")
    private Integer page;

    @Min(1) @Max(100)
    @Description("每页条数，最多 100")
    @Schema(defaultValue = "10")
    private Integer pageSize;
}
