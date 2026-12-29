package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.OptBoolean;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.Data;

/** ExpenseCreateReq：仅包含接口允许写入的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExpenseCreateReq {

    /** 新增时关联的已有设备，与 newDevice 二选一；均为空时不关联。 */
    private Long deviceId;

    /** 随支出一起创建并关联的设备。 */
    @Valid
    private DeviceCreateReq newDevice;

    /**
     * 支付平台原始交易金额
     */
    @Digits(integer = 8, fraction = 2, message = "交易金额最多8位整数、两位小数")
    private BigDecimal transactionAmount;

    /** 原交易累计退款金额（人民币元），未记录时为空，零表示未退款。 */
    @Digits(integer = 8, fraction = 2, message = "退款金额最多8位整数、两位小数")
    private BigDecimal refundAmount;

    /** 支付宝手机账单实际计入本行的完整退款单号，独立负支出仅传自身单号。 */
    @JsonSetter(nulls = Nulls.FAIL)
    private List<String> alipayRefundIds;

    /**
     * 记账金额，计入支出统计
     */
    @NotNull
    @Digits(integer = 8, fraction = 2, message = "记账金额最多8位整数、两位小数")
    private BigDecimal bookkeepingAmount;

    @NotNull
    private Long expenseTypeId;

    /** 本人支出标签，省略时不关联标签。 */
    @JsonSetter(nulls = Nulls.FAIL)
    private List<String> tagIds;

    /**
     * 支付方式
     */
    @NotNull(message = "请选择支付方式")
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
    @JsonFormat(shape = JsonFormat.Shape.STRING, lenient = OptBoolean.FALSE)
    @NotNull(message = "请选择支出日期")
    private LocalDate expenseDate;

    /** 当天的本地时刻，未填写时只记日期，零点为有效时刻。 */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm:ss", lenient = OptBoolean.FALSE)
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
}
