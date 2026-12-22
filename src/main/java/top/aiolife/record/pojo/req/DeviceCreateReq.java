package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;
import top.aiolife.core.constant.ItemRating;
import top.aiolife.core.id.AttachmentKey;

/** DeviceCreateReq：仅包含接口允许写入的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DeviceCreateReq {

    /**
     * 设备的名称
     */
    @Size(max = 255, message = "设备名称不能超过 255 个字符")
    @NotBlank(message = "请输入设备名称")
    private String name;

    /** 是否固定到首页：0=否，1=是。 */
    @Min(0)
    @Max(1)
    private Integer isPinned;

    /** 喜爱度：0=未评分，1至5表示红心数量。 */
    @Min(ItemRating.UNRATED)
    @Max(ItemRating.MAX)
    private Integer rating;

    /**
     * 设备配置
     */
    @Size(max = 255)
    private String spec;

    /**
     * 设备类型
     */
    @Size(max = 255)
    private String type;

    /**
     * 设备状态
     */
    @Size(max = 255)
    private String status;

    /**
     * 备注
     */
    @Size(max = 255)
    private String remark;

    /**
     * 设备的购买日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate purchaseDate;

    /**
     * 设备的购买价格
     */
    @DecimalMin("0")
    @Digits(integer = 8, fraction = 2)
    private BigDecimal purchasePrice;

    /**
     * 设备的购买地点
     */
    @Size(max = 255)
    private String purchasePlace;

    /**
     * 图片文件ID
     */
    @Pattern(regexp = AttachmentKey.PATTERN)
    private String fileId;

    /**
     * 设备的结束日期（用于计算日均费用）
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
}
