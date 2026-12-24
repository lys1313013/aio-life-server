package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;
import top.aiolife.record.pojo.enums.GoalTypeEnum;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

/** GoalUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class GoalUpdateReq extends UpdateFields {

    /** 独立周期规则，空表示一次性目标。 */
    @Valid
    private GoalCycleReq cycleRule;

    public void setCycleRule(GoalCycleReq cycleRule) {
        this.cycleRule = provided("cycleRule", cycleRule);
    }

    /** 进度来源：manual 手动，view 统计视图，graphql 自定义只读查询。 */
    @Size(max = 16)
    @JsonSetter(nulls = Nulls.FAIL)
    private String progressMode;
    /** 一次性目标的统计视图，按目标起止日期聚合。 */
    @Valid
    private StatisticMeasureReq viewMeasure;

    public void setViewMeasure(StatisticMeasureReq viewMeasure) {
        this.viewMeasure = provided("viewMeasure", viewMeasure);
    }

    /** 自定义 GraphQL 查询文本。 */
    @Size(max = 32768)
    private String progressQuery;
    /** GraphQL 固定变量，JSON 对象文本。 */
    @Size(max = 16384)
    private String progressVariables;
    /** 变量到目标上下文的绑定，JSON 对象文本。 */
    @Size(max = 16384)
    private String progressVariableBindings;
    /** 相对于 GraphQL data 的数值路径，支持对象字段和数组下标。 */
    @Size(max = 256)
    private String progressValuePath;
    /** 达标比较：gte 达到，gt 超过。 */
    @Size(max = 8)
    @JsonSetter(nulls = Nulls.FAIL)
    private String targetOperator;

    /** 是否固定到首页：0=否，1=是。 */
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isPinned;


    @NotNull
    private Long id;

    /**
     * 目标类型：1=日目标，2=周目标，3=月度目标，4=季度目标，5=半年目标，6=年度目标，7=三年目标，8=五年目标，9=十年目标，10=人生目标
     *
     * @see GoalTypeEnum
     */
    @Schema(implementation = GoalTypeEnum.class)
    private Integer type;

    /**
     * 目标标题
     */
    private String title;

    /**
     * 目标描述
     */
    private String description;

    /**
     * 目标详细内容/行动计划
     */
    private String content;

    /**
     * 目标状态：not_started/in_progress/completed/on_hold
     *
     * @see ProgressStatusEnum
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private ProgressStatusEnum status;

    /**
     * 目标值（如：100本书）
     */
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal targetValue;

    /**
     * 当前值（如：已完成50本）
     */
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal currentValue;

    /**
     * 年份（用于年度目标筛选）
     */
    private Integer year;

    /**
     * 月份（用于月度目标筛选）
     */
    private Integer month;

    /**
     * 日期（用于日目标筛选）
     */
    private Integer day;

    /**
     * 父目标ID
     * <p>用于建立目标层级关系，如月度目标的父目标为年度目标</p>
     */
    private Long parentId;

    /**
     * 开始时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startDate;

    /**
     * 结束时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endDate;

    /**
     * 目标标签数组
     */
    private List<String> tags;

    public void setProgressQuery(String progressQuery) {
        this.progressQuery = provided("progressQuery", progressQuery);
    }

    public void setProgressVariables(String progressVariables) {
        this.progressVariables = provided("progressVariables", progressVariables);
    }

    public void setProgressVariableBindings(String progressVariableBindings) {
        this.progressVariableBindings = provided("progressVariableBindings", progressVariableBindings);
    }

    public void setProgressValuePath(String progressValuePath) {
        this.progressValuePath = provided("progressValuePath", progressValuePath);
    }

    public void setType(Integer type) {
        this.type = provided("type", type);
    }

    public void setTitle(String title) {
        this.title = provided("title", title);
    }

    public void setDescription(String description) {
        this.description = provided("description", description);
    }

    public void setContent(String content) {
        this.content = provided("content", content);
    }

    public void setTargetValue(BigDecimal targetValue) {
        this.targetValue = provided("targetValue", targetValue);
    }

    public void setCurrentValue(BigDecimal currentValue) {
        this.currentValue = provided("currentValue", currentValue);
    }

    public void setYear(Integer year) {
        this.year = provided("year", year);
    }

    public void setMonth(Integer month) {
        this.month = provided("month", month);
    }

    public void setDay(Integer day) {
        this.day = provided("day", day);
    }

    public void setParentId(Long parentId) {
        this.parentId = provided("parentId", parentId);
    }

    public void setStartDate(LocalDateTime startDate) {
        this.startDate = provided("startDate", startDate);
    }

    public void setEndDate(LocalDateTime endDate) {
        this.endDate = provided("endDate", endDate);
    }

    public void setTags(List<String> tags) {
        this.tags = provided("tags", tags);
    }
}
