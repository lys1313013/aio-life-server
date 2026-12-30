package top.aiolife.record.mcp.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import top.aiolife.mcp.annotation.McpDescription;

/**
 * 目标查询请求（AI接口专用）
 *
 * @author Lys
 * @date 2026/08/30
 */
@Data
public class GoalQueryMcpReq {

    @McpDescription("目标类型筛选：1-日目标，2-周目标，3-月度目标，4-季度目标，5-半年目标，6-年度目标，7-三年目标，8-五年目标，9-十年目标，10-人生目标")
    private Integer type;

    @McpDescription("状态筛选：not_started/in_progress/completed/on_hold")
    @Schema(allowableValues = {"not_started", "in_progress", "completed", "on_hold"})
    private String status;

    @McpDescription("关键词，模糊匹配标题/描述/标签")
    private String keyword;

    @McpDescription("年份筛选（用于年度/月度目标）")
    private Integer year;

    @McpDescription("月份筛选（用于月度目标，需配合 year）")
    private Integer month;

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
