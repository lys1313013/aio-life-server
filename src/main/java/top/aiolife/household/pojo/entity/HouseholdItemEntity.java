package top.aiolife.household.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 单件生活用品，编辑时允许清空可选属性。 */
@Getter
@Setter
@TableName("household_item")
public class HouseholdItemEntity extends BaseEntity {
    private Long userId;

    /** 0 表示未编号。仅排序动作写入，普通编辑不能改变顺序。 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer sortOrder;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long typeId;

    private String name;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String brand;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String spec;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String color;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate purchaseDate;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal purchasePrice;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String purchasePlace;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate startDate;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate endDate;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate expiryDate;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer afterOpenMonths;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer replacementDays;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String location;

    private Integer status;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
    /** 仅从购物页面录入时写入，普通表单编辑不修改订单来源。 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String sourcePlatform;

    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String sourceOrderId;

    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String sourceProductId;

    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String sourceItemId;

    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer sourceUnitIndex;
}
