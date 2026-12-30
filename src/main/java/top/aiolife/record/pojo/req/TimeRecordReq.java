package top.aiolife.record.pojo.req;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.mcp.annotation.McpDescription;

/**
 * 时间记录请求体类
 *
 * @author Lys
 * @date 2026-02-22 17:34
 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@TableName("time_record")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TimeRecordReq extends UpdateFields {

    /**
     * 主键ID
     */
    @TableId
    @McpDescription("主键ID")
    private String id;

    /**
     * 分类id
     */
    @McpDescription("分类id")
    private String categoryId;

    /**
     * 日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @McpDescription("日期，格式：yyyy-MM-dd")
    private LocalDate date;

    /**
     * 开始分钟（当天 0:00 起的分钟数，0–1439，包含该分钟）
     */
    @McpDescription("开始分钟（从 0:00 开始的分钟数，0–1439，包含该分钟）")
    private Integer startMinute;
    /**
     * 结束分钟（当天 0:00 起的分钟数，0–1439，包含该分钟）
     */
    @McpDescription("结束分钟（从 0:00 开始的分钟数，0–1439，包含该分钟）")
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
     * 关联业务类型，对应 RelateTypeEnum
     */
    @McpDescription("关联业务类型：1-阅读，2-观影")
    private Integer relateType;

    /**
     * 关联业务ID
     */
    @McpDescription("关联业务ID")
    private Long relateId;

    /** 本次编辑读取的运动明细版本，仅在 REST 替换明细时校验。 */
    private String exerciseVersion;

    /**
     * 关联的练习记录
     */
    @McpDescription("关联的练习记录列表")
    List<ExerciseRecordReq> exercises;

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

    public void setExercises(List<ExerciseRecordReq> value) {
        this.exercises = provided("exercises", value);
    }
}
