package top.aiolife.record.pojo.entity;

import top.aiolife.core.pojo.entity.BaseEntity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 电子产品
 *
 * @author Lys
 * @date 2025/04/04 19:14
 */
@Getter
@Setter
@TableName("device")
public class DeviceEntity extends BaseEntity {

    /**
     * 用户ID
     */
    private Long userId;

    /** 0 表示未编号。仅排序动作写入，普通编辑不能改变顺序。 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Integer sortOrder;

    /**
     * 设备的名称
     */
    private String name;

    /** 是否固定到首页：0=否，1=是。 */
    private Integer isPinned;

    /** 喜爱度：0=未评分，1至5表示红心数量。 */
    private Integer rating;

    /**
     * 设备配置
     */
    private String spec;

    /**
     * 设备类型
     */
    private String type;

    /**
     * 设备状态
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

    /**
     * 设备的购买日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate purchaseDate;

    /**
     * 设备的购买价格
     */
    private BigDecimal purchasePrice;

    /**
     * 设备的购买地点
     */
    private String purchasePlace;

    /**
     * 图片文件ID
     */
    /** 从 file 业务关联填充，不映射业务表字段。 */
    @TableField(exist = false)
    private String fileId;

    /**
     * 设备的结束日期（用于计算日均费用）
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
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
