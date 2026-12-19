package top.aiolife.membership.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import top.aiolife.core.pojo.entity.BaseEntity;

/**
 * 会员记录实体
 *
 * @author Lys
 * @date 2026/08/06
 */
@Getter
@Setter
@ToString
@TableName("membership_record")
public class MembershipRecordEntity extends BaseEntity {

    private Long userId;

    private String name;

    /**
     * video/music/shopping/lifestyle/cloud/reading/study/game/AI/other
     */
    private String category;

    private String provider;

    private Long providerId;

    private String icon;

    private String color;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expiryDate;

    private BigDecimal price;

    /**
     * 计费周期，取值与 MembershipRecordWriteService 中的 BILLING_CYCLES 一致
     */
    private String billingCycle;

    private BigDecimal monthlyAmount;

    private Integer autoRenew;

    /** 是否固定到首页：0=否，1=是。 */
    private Integer isPinned;

    private String remark;
}
