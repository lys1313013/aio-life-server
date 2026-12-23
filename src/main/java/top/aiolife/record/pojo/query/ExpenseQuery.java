package top.aiolife.record.pojo.query;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import top.aiolife.record.enums.LedgerSort;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025-11-29 21:32
 */
@Data
public class ExpenseQuery {

    private List<String> tagIds;

    /** ANY、ALL、EXCLUDE 与 tagIds 组合；TAGGED、UNTAGGED 不传 ID。 */
    private String tagMatchMode;

    /**
     * 分类id
     */
    private String expenseTypeId;

    /**
     * 支付方式id
     */
    private String payTypeId;

     /**
     * 年份
     */
    private String year;

    /**
     * 备注
     */
    private String remark;

     /**
     * 交易对方
     */
    private String counterparty;

    /**
     * 交易描述
     */
    private String expenseDesc;

     /**
     * 支出开始时间
     */
     @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

     /**
     * 支出结束时间
     */
     @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;

    /** 日历明细范围的结束时间，不包含该时刻；旧 endTime 仍保持包含语义。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTimeBefore;

    /** 明细排序，金额使用记账金额。 */
    private LedgerSort sort;
}
