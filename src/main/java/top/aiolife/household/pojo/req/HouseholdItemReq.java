package top.aiolife.household.pojo.req;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;
import top.aiolife.core.id.AttachmentKey;

/** 完整的生活用品表单，未填写的可选值在替换时清空。 */
@Data
public class HouseholdItemReq {
    @Positive
    private Long typeId;

    @NotBlank
    @Size(max = 100)
    private String name;

    @Size(max = 100)
    private String brand;

    @Size(max = 255)
    private String spec;

    @Size(max = 50)
    private String color;

    private LocalDate purchaseDate;

    @PositiveOrZero
    @Digits(integer = 8, fraction = 2)
    private BigDecimal purchasePrice;

    @Size(max = 255)
    private String purchasePlace;

    private LocalDate startDate;
    private LocalDate endDate;
    private LocalDate expiryDate;

    @Positive
    @Max(1200)
    private Integer afterOpenMonths;

    @Positive
    @Max(36525)
    private Integer replacementDays;

    @Size(max = 100)
    private String location;

    @NotNull
    @Min(0)
    @Max(3)
    private Integer status;

    @Size(max = 500)
    private String remark;

    @Pattern(regexp = AttachmentKey.PATTERN)
    private String fileId;
}
