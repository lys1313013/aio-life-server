package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import lombok.Data;

/** ExpenseVO：仅包含接口需要返回的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExpenseVO {

    private List<ExpenseTagVO> tags;

    private Long id;

    private Long deviceId;

    private String deviceName;

    private BigDecimal transactionAmount;

    /** 原交易累计退款金额（人民币元），未记录时为空，零表示未退款。 */
    private BigDecimal refundAmount;


    /**
     * 记账金额
     */
    private BigDecimal bookkeepingAmount;

    private Long expenseTypeId;

    /**
     * 支付方式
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

    /** 页面显示的记录时间。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    /** 页面显示的记录时间。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
}
