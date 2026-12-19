package top.aiolife.record.mcp.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import top.aiolife.mcp.annotation.McpDescription;
import lombok.Data;
import java.math.BigDecimal;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;

/**
 * 目标进展更新请求（AI接口专用）
 *
 * @author Lys
 * @date 2026/08/30
 */
@Data
public class GoalProgressUpdateMcpReq {

    @McpDescription("目标 ID（应优先通过 goal_query 获取，须属于当前用户）")
    @NotBlank
    @Pattern(regexp = "^[1-9][0-9]*$")
    private String goalId;

    @McpDescription("更新当前值；与 status 至少传一个")
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    @JsonSetter(nulls = Nulls.FAIL)
    private BigDecimal currentValue;

    @McpDescription("状态：in_progress=进行中 / completed=已完成 / on_hold=搁置")
    @Schema(allowableValues = {"in_progress", "completed", "on_hold"})
    @JsonSetter(nulls = Nulls.FAIL)
    private String status;
}
