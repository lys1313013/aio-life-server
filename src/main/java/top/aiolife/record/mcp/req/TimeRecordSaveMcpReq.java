package top.aiolife.record.mcp.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import lombok.Data;
import top.aiolife.mcp.annotation.McpDescription;

/**
 * MCP 时间记录保存请求体
 */
@Data
public class TimeRecordSaveMcpReq {

    @McpDescription("分类id")
    private String categoryId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @McpDescription("日期，格式 yyyy-MM-dd；省略为今天。历史日期必须显式提供 startMinute/endMinute")
    private LocalDate date;

    @McpDescription("标题，可省略")
    private String title;

    @McpDescription("开始分钟（0–1439，包含该分钟）；与 endMinute 一起提供，省略时追加今天末条记录之后至当前时刻")
    @Min(0)
    @Max(1439)
    private Integer startMinute;

    @McpDescription("结束分钟（0–1439，包含该分钟），不得早于 startMinute；时长自动计算")
    @Min(0)
    @Max(1439)
    private Integer endMinute;

    @McpDescription("描述")
    private String description;
}
