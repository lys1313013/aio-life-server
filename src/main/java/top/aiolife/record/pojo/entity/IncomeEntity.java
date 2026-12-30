package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.IdentityEntity;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/09/14 21:05
 */
@Getter
@Setter
@TableName("income")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class IncomeEntity extends IdentityEntity {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /**
     * 收入金额，未减税额
     */
    private BigDecimal grossAmount;
    /**
     * 收入时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate incomeDate;

    private String remark;
    private Long userId;
    private Long createUser;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    private Long updateUser;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    @TableLogic
    private Integer isDeleted;
    /**
     * 收入类型ID
     */
    private Long incomeTypeId;
    /**
     * 收入税额；NULL表示未记录，0表示零税额
     */
    private BigDecimal taxAmount;

    @Override
    protected Object identityKey() {
        return id;
    }
}
