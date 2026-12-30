package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;
import top.aiolife.record.pojo.enums.GoalTypeEnum;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.statistics.pojo.vo.StatisticMeasureVO;

/** GoalVO：仅包含接口需要返回的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class GoalVO {

    /** 独立周期规则，空表示一次性目标。 */
    private GoalCycleVO cycleRule;

    /** 本期实际起止日期，含边界。 */
    private String periodStart;

    private String periodEnd;
    /** active、skipped、future、ended、paused。 */
    private String cycleState;
    /** 本期实际达标天数及应执行天数。 */
    private Integer achievedDays;

    private Integer eligibleDays;
    /** 与条件顺序一致的整期实绩，今日有效时另给当日实绩。 */
    private List<String> conditionNames;

    private List<String> conditionUnits;
    private List<BigDecimal> periodValues;
    private List<BigDecimal> todayValues;
    /** 仅按日期查看周期时返回，数值按条件顺序排列。 */
    private List<GoalDayVO> periodDays;

    /** 进度来源：manual 手动，view 统计视图，graphql 自定义只读查询。 */
    private String progressMode;
    /** 一次性目标的统计视图，按目标起止日期聚合。 */
    private StatisticMeasureVO viewMeasure;

    /** 自定义 GraphQL 查询文本。 */
    private String progressQuery;
    /** GraphQL 固定变量，JSON 对象文本。 */
    private String progressVariables;
    /** 变量到目标上下文的绑定，JSON 对象文本。 */
    private String progressVariableBindings;
    /** 相对于 GraphQL data 的数值路径，支持对象字段和数组下标。 */
    private String progressValuePath;
    /** 达标比较：gte 达到，gt 超过。 */
    private String targetOperator;

    /** 是否固定到首页：0=否，1=是。 */
    private Integer isPinned;

    /** 首页固定顺序，越小越靠前。 */
    private Integer pinnedSortOrder;

    private Long id;

    /**
     * 目标类型：1=日，2=周，3=月，4=季度，5=半年，6=年度，7=三年，8=五年，9=十年，10=人生
     *
     * @see GoalTypeEnum
     */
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
    private ProgressStatusEnum status;

    /**
     * 目标值（如：100本书）
     */
    private BigDecimal targetValue;

    /**
     * 当前值（如：已完成50本）
     */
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
     * 完成时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime completedAt;

    /**
     * 目标标签数组
     */
    private List<String> tags;

    /**
     * 已完成子目标数量（非数据库字段）
     */
    private Integer completedCount;

    /**
     * 子目标总数（非数据库字段）
     */
    private Integer totalCount;
    /** 最近成功计算时间；失败时保留上次成功值和时间。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime progressCheckedAt;
    /** 最近计算错误；NULL 表示无错误。 */
    private String progressError;
    /** 目标配置修订号，用于拒绝编辑期间过期的计算结果。 */
    private Long progressVersion;
}
