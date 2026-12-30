package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.mcp.annotation.McpDescription;

/**
 * 更新时迹。未提交的起止分钟保留原值；合并后结束不得早于开始，时长由服务端计算。
 *
 * @author Lys
 * @date 2026-02-22 17:34
 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TimeRecordUpdateReq extends UpdateFields {

    /**
     * 时迹分类 ID，从时迹分类查询接口获取；省略保留原分类。
     */
    @McpDescription("分类id")
    private String categoryId;

    /**
     * 记录日期，省略保留原日期。
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @McpDescription("日期，格式：yyyy-MM-dd")
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate date;

    /**
     * 开始分钟（当天 0:00 起的分钟数，0–1439，包含该分钟）
     */
    @McpDescription("开始分钟（从 0:00 开始的分钟数，0–1439，包含该分钟）")
    @Min(0)
    @Max(1439)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer startMinute;
    /**
     * 结束分钟（当天 0:00 起的分钟数，0–1439，包含该分钟）
     */
    @McpDescription("结束分钟（从 0:00 开始的分钟数，0–1439，包含该分钟）")
    @Min(0)
    @Max(1439)
    @JsonSetter(nulls = Nulls.FAIL)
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

    /** 替换或清空运动明细时，回传打开本次编辑时从时迹详情取得的版本。 */
    @Schema(description = "提交 exercises（含 [] 或 null）时必填，原样回传本次编辑读取的时迹详情 exerciseVersion")
    private String exerciseVersion;

    /** 关联的练习记录 */
    @McpDescription("提交时须同时回传原 exerciseVersion。省略保留并跟随日期移动，null 或空列表清空原明细")
    @Valid
    List<@NotNull TimeRecordExerciseReq> exercises;

    public void setCategoryId(String value) {
        this.categoryId = provided("categoryId", value);
    }

    public void setTitle(String value) {
        this.title = provided("title", value);
    }

    public void setDescription(String value) {
        this.description = provided("description", value);
    }

    public void setRelateType(Integer value) {
        this.relateType = provided("relateType", value);
    }

    public void setRelateId(Long value) {
        this.relateId = provided("relateId", value);
    }

    public void setExercises(List<TimeRecordExerciseReq> value) {
        this.exercises = provided("exercises", value);
    }
}
