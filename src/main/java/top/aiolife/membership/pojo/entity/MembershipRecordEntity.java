package top.aiolife.membership.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import top.aiolife.core.pojo.entity.BaseEntity;

/**
 * 会员记录实体
 *
 * @author Lys
 * @date 2026/08/06
 */
@Getter
@Setter
@ToString
@TableName("membership_record")
public class MembershipRecordEntity extends BaseEntity {

    private Long userId;

    /** 0 表示未编号。仅排序动作写入，普通编辑不能改变顺序。 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer sortOrder;

    private String name;

    /**
     * video/music/shopping/lifestyle/cloud/reading/study/tool/game/AI/other
     */
    private String category;

    private String provider;

    private Long providerId;

    private String icon;

    private String color;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expiryDate;

    private BigDecimal price;

    /**
     * 计费周期，lifetime 表示终生，此时到期日为空、月均和自动续费均为零。
     */
    private String billingCycle;

    private BigDecimal monthlyAmount;

    private Integer autoRenew;

    /** 是否固定到首页：0=否，1=是。 */
    private Integer isPinned;

    private String remark;
}
