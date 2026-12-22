package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.constant.ItemRating;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.web.UpdateFields;

/** DeviceUpdateReq：仅包含接口允许写入的字段。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DeviceUpdateReq extends UpdateFields {

    /**
     * 设备的名称
     */
    @Size(max = 255, message = "设备名称不能超过 255 个字符")
    @Pattern(regexp = "(?s).*\\S.*", message = "请输入设备名称")
    @JsonSetter(nulls = Nulls.FAIL)
    private String name;

    /** 是否固定到首页：0=否，1=是。 */
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isPinned;

    /** 喜爱度：0=未评分，1至5表示红心数量。 */
    @Min(ItemRating.UNRATED)
    @Max(ItemRating.MAX)
    @JsonSetter(nulls = Nulls.FAIL)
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

    public void setSpec(String spec) {
        this.spec = provided("spec", spec);
    }

    public void setType(String type) {
        this.type = provided("type", type);
    }

    public void setStatus(String status) {
        this.status = provided("status", status);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }

    public void setPurchaseDate(LocalDate purchaseDate) {
        this.purchaseDate = provided("purchaseDate", purchaseDate);
    }

    public void setPurchasePrice(BigDecimal purchasePrice) {
        this.purchasePrice = provided("purchasePrice", purchasePrice);
    }

    public void setPurchasePlace(String purchasePlace) {
        this.purchasePlace = provided("purchasePlace", purchasePlace);
    }

    public void setFileId(String fileId) {
        this.fileId = provided("fileId", fileId);
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = provided("endDate", endDate);
    }
}
