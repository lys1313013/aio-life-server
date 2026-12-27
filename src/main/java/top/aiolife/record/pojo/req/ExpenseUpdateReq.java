package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** ExpenseUpdateReq：仅包含接口允许写入的字段。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExpenseUpdateReq extends UpdateFields {

    @NotNull
    private Long id;

    /**
     * 支付平台原始交易金额
     */
    @Digits(integer = 8, fraction = 2, message = "交易金额最多8位整数、两位小数")
    private BigDecimal transactionAmount;

    /** 原交易累计退款金额（人民币元），未记录时为空，零表示未退款。 */
    @Digits(integer = 8, fraction = 2, message = "退款金额最多8位整数、两位小数")
    private BigDecimal refundAmount;

    /**
     * 记账金额，计入支出统计
     */
    @JsonSetter(nulls = Nulls.FAIL)
    @Digits(integer = 8, fraction = 2, message = "记账金额最多8位整数、两位小数")
    private BigDecimal bookkeepingAmount;

    @JsonSetter(nulls = Nulls.FAIL)
    private Long expenseTypeId;

    /** 本人支出标签，空数组清空，省略时编辑保留。 */
    @JsonSetter(nulls = Nulls.FAIL)
    private List<String> tagIds;

    public void setTagIds(List<String> value) { tagIds = provided("tagIds", value); }

    /**
     * 支付方式
     */
    @JsonSetter(nulls = Nulls.FAIL)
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

    /**
     * 支出时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDateTime expenseTime;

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

    public void setTransactionAmount(BigDecimal transactionAmount) {
        this.transactionAmount = provided("transactionAmount", transactionAmount);
    }

    public void setRefundAmount(BigDecimal refundAmount) {
        this.refundAmount = provided("refundAmount", refundAmount);
    }

    public void setPayTypeId(Long payTypeId) {
        this.payTypeId = provided("payTypeId", payTypeId);
    }

    public void setCounterparty(String counterparty) {
        this.counterparty = provided("counterparty", counterparty);
    }

    public void setCounterpartyAcct(String counterpartyAcct) {
        this.counterpartyAcct = provided("counterpartyAcct", counterpartyAcct);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = provided("transactionId", transactionId);
    }

    public void setExpenseDesc(String expenseDesc) {
        this.expenseDesc = provided("expenseDesc", expenseDesc);
    }

    public void setMerchantOrderNo(String merchantOrderNo) {
        this.merchantOrderNo = provided("merchantOrderNo", merchantOrderNo);
    }

    public void setTransactionStatus(String transactionStatus) {
        this.transactionStatus = provided("transactionStatus", transactionStatus);
    }
}
