package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.pojo.entity.IdentityEntity;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/10/03 21:02
 */
@Getter
@Setter
@ToString
@TableName(value = "expense", autoResultMap = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExpenseEntity extends IdentityEntity {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /**
     * 支付平台原始交易金额；与记账金额可以不同
     */
    private BigDecimal transactionAmount;

    /** 原交易累计退款金额（人民币元），未记录时为空，零表示未退款。 */
    private BigDecimal refundAmount;

    /** 导入时计入本笔支出的支付宝退款单号，后续编辑金额或备注不改动原始批次。 */
    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> alipayRefundIds;

    /**
     * 记账金额，计入支出统计；退款或手工调整后可与原始交易金额不同
     */
    private BigDecimal bookkeepingAmount;

    private Long expenseTypeId;

    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> tagIds;

    private Long userId;

    /**
     * 必填支付方式，指向公共或本人的 pay_type 基础项。
     */
    private Long payTypeId;
    /**
     * 交易对方
     */
    private String counterparty;

    /**
     * 对方账号
     */
    private String counterpartyAcct;

    /**
     * 备注
     */
    private String remark;

    /** 支出发生的本地日期，按此日期归账。 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expenseDate;

    /** 当天的本地时刻，未填写时只记日期，零点为有效时刻。 */
    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime expenseTime;

    /**
     * 交易号
     */
    private String transactionId;

    /**
     * 交易描述
     */
    private String expenseDesc;

    /**
     * 商家订单号
     */
    private String merchantOrderNo;

    /**
     * 交易状态
     */
    private String transactionStatus;

    @TableLogic
    private Integer isDeleted;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    private Long createUser;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    private Long updateUser;

    @Override
    protected Object identityKey() {
        return id;
    }
}
