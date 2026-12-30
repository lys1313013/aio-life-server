package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;
import top.aiolife.mcp.annotation.McpDescription;

/**
 * 新增时迹。分钟采用闭区间，结束不得早于开始；时长由服务端计算。
 *
 * @author Lys
 * @date 2026-02-22 17:34
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TimeRecordSaveReq {

    /**
     * 时迹分类 ID，从时迹分类查询接口获取；省略表示未分类。
     */
    @McpDescription("分类id")
    private String categoryId;

    /**
     * 记录日期，省略使用服务端今天。
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @McpDescription("日期，格式：yyyy-MM-dd")
    private LocalDate date;

    /**
     * 开始分钟（当天 0:00 起的分钟数，0–1439，包含该分钟）
     */
    @McpDescription("开始分钟（从 0:00 开始的分钟数，0–1439，包含该分钟）")
    @NotNull
    @Min(0)
    @Max(1439)
    private Integer startMinute;
    /**
     * 结束分钟（当天 0:00 起的分钟数，0–1439，包含该分钟）
     */
    @McpDescription("结束分钟（从 0:00 开始的分钟数，0–1439，包含该分钟）")
    @NotNull
    @Min(0)
    @Max(1439)
    private Integer endMinute;
    /**
     * 标题
     */
    @McpDescription("标题")
    private String title;
    /**
     * 描述
     */
    @McpDescription("描述")
    private String description;
    /**
     * 关联业务类型：1=阅读，2=观影；与 relateId 一起提交。
     */
    @McpDescription("关联业务类型：1-阅读，2-观影")
    @Schema(allowableValues = {"1", "2"})
    private Integer relateType;

    /**
     * 关联业务ID
     */
    @McpDescription("关联业务ID")
    private Long relateId;

    /**
     * 关联的练习记录
     */
    @McpDescription("关联的练习记录列表")
    @Valid
    List<@NotNull TimeRecordExerciseReq> exercises;
}
