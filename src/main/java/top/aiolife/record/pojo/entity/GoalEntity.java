package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.pojo.entity.IdentityEntity;
import top.aiolife.record.pojo.enums.GoalTypeEnum;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

/**
 * 目标实体
 *
 * <p>支持从日目标到人生目标的多层级目标管理</p>
 *
 * @author Lys
 * @date 2026/03/30
 * @see GoalTypeEnum
 * @see ProgressStatusEnum
 */
@Getter
@Setter
@ToString
@TableName(value = "goal", autoResultMap = true)
public class GoalEntity extends IdentityEntity {

    /** 独立周期规则（JSON 对象文本），空表示一次性目标。 */
    private String cycleRule;
    /** 仅服务端写入的按日记录、暂停区间和历史规则。 */
    private String cycleLog;

    /** 进度来源：manual 手动，view 统计视图，graphql 自定义只读查询。 */
    private String progressMode;
    /** 一次性目标的统计视图，按目标起止日期聚合。 */
    private String viewMeasure;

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


    /**
     * 目标ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 目标类型：1=日目标，2=周目标，3=月度目标，4=季度目标，5=半年目标，6=年度目标，7=三年目标，8=五年目标，9=十年目标，10=人生目标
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
     * 目标标签数组，对应 jsonb 列
     */
    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> tags;

    /**
     * 是否删除：0=未删除，1=已删除
     */
    private Integer isDeleted;

    /**
     * 创建时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    /**
     * 创建人ID
     */
    private Long createUser;

    /**
     * 更新人ID
     */
    private Long updateUser;

    /**
     * 已完成子目标数量（非数据库字段）
     */
    @TableField(exist = false)
    private Integer completedCount;

    /**
     * 子目标总数（非数据库字段）
     */
    @TableField(exist = false)
    private Integer totalCount;
    /** 最近成功计算时间；失败时保留上次成功值和时间。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime progressCheckedAt;
    /** 最近计算错误；NULL 表示无错误。 */
    private String progressError;
    /** 目标配置修订号，用于拒绝编辑期间过期的计算结果。 */
    private Long progressVersion;
    /** 最近一次刷新请求标识；只供并发快照回写校验，不向客户端暴露。 */
    private String progressRefreshId;

    @Override
    protected Object identityKey() {
        return id;
    }
}
