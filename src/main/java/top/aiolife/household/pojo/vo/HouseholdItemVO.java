package top.aiolife.household.pojo.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

@Data
public class HouseholdItemVO {
    private Long id;
    private String fileId;
    private String typeName;
    /** 包装日期和开封有效期取较早值。 */
    private LocalDate effectiveExpiryDate;

    private LocalDate replacementDate;
    private Long typeId;
    private String name;
    private String brand;
    private String spec;
    private String color;
    private LocalDate purchaseDate;
    private BigDecimal purchasePrice;
    private String purchasePlace;
    private LocalDate startDate;
    private LocalDate endDate;
    private LocalDate expiryDate;
    private Integer afterOpenMonths;
    private Integer replacementDays;
    private String location;
    private Integer status;
    private String remark;
}
