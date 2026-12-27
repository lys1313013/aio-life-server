package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/** IncomeCreateReq：仅包含接口允许写入的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class IncomeCreateReq {

    /**
     * 收入金额，未减税额
     */
    @NotNull
    @Digits(integer = 8, fraction = 2, message = "收入金额最多8位整数、两位小数")
    private BigDecimal grossAmount;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @NotNull
    private LocalDate incomeDate;

    private String remark;

    /**
     * 收入类型ID
     */
    @NotNull
    private Long incomeTypeId;

    /**
     * 收入税额；NULL表示未记录，0表示零税额
     */
    @Digits(integer = 8, fraction = 2, message = "税额最多8位整数、两位小数")
    private BigDecimal taxAmount;
}
