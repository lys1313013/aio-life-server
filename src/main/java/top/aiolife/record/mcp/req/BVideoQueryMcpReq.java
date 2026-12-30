package top.aiolife.record.mcp.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import top.aiolife.mcp.annotation.McpDescription;

/**
 * B站学习视频查询请求（AI接口专用）
 *
 * @author Lys
 * @date 2026/08/30
 */
@Data
public class BVideoQueryMcpReq {

    @McpDescription("标题模糊搜索")
    private String title;

    @McpDescription("状态筛选：not_started/in_progress/on_hold/completed")
    @Schema(allowableValues = {"not_started", "in_progress", "completed", "on_hold"})
    private String status;

    @McpDescription("页码，默认 1")
    @Min(1)
    @Schema(defaultValue = "1")
    private Integer page;

    @McpDescription("每页条数，默认 10，最大 100")
    @Min(1)
    @Max(100)
    @Schema(defaultValue = "10")
    private Integer pageSize;
}
