package top.aiolife.wardrobe.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.pojo.entity.BaseEntity;

/**
 * 衣柜衣物实体
 */
@Getter
@Setter
@ToString
@TableName(value = "wardrobe_item", autoResultMap = true)
public class WardrobeItemEntity extends BaseEntity {

    /**
     * 衣物名称
     */
    private String name;

    /** 是否固定到首页：0=否，1=是。 */
    private Integer isPinned;

    /** 喜爱度：0=未评分，1至5表示红心数量。 */
    private Integer rating;

    /** 衣物状态：1=使用中，4=吃灰中，2=已损坏，3=已送人。 */
    private String status;

    /**
     * 分类ID
     */
    private Long categoryId;

    /**
     * 颜色
     */
    private String color;

    /**
     * 品牌
     */
    private String brand;

    /**
     * 适用季节数组:春、夏、秋、冬，对应 jsonb 列
     */
    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> season;

    /**
     * 购买日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate purchaseDate;

    /**
     * 购入价格
     */
    private BigDecimal purchasePrice;

    /**
     * 图片文件ID
     */
    /** 从 file 业务关联填充，不映射业务表字段。 */
    @TableField(exist = false)
    private String fileId;

    /**
     * 尺码
     */
    private String size;

    /**
     * 备注
     */
    private String remark;

    /**
     * 用户ID
     */
    private Long userId;

    /** 0 表示未编号。仅排序动作写入，普通编辑不能改变顺序。 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer sortOrder;
    /** 采集来源平台：jd或taobao；手工录入及历史记录为空。 */
    private String sourcePlatform;

    /** 来源订单ID，保持第三方原始字符串。 */
    private String sourceOrderId;

    /** 来源商品ID，来自采集行sku，保持原始字符串。 */
    private String sourceProductId;

    /** 订单内稳定商品明细标识，区分同商品的规格或多行。 */
    private String sourceItemId;

    /** 来源商品行内件序号，从1开始。 */
    private Integer sourceUnitIndex;

}
