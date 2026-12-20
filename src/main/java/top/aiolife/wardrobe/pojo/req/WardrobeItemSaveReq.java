package top.aiolife.wardrobe.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.constant.ItemRating;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.web.UpdateFields;

/**
 * 衣物请求 DTO
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class WardrobeItemSaveReq extends UpdateFields {


    /**
     * 衣物名称
     */
    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = "(?s).*\\S.*", message = "请输入衣物名称")
    @Size(max = 100)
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

    /** 衣物状态：1=使用中，4=吃灰中，2=已损坏，3=已送人。 */
    @Pattern(regexp = "[1-4]", message = "衣物状态无效")
    @JsonSetter(nulls = Nulls.FAIL)
    private String status;

    /**
     * 分类ID
     */
    private Long categoryId;

    /**
     * 颜色
     */
    private String color;

    /**
     * 品牌
     */
    private String brand;

    /**
     * 适用季节数组:春、夏、秋、冬
     */
    @Size(max = 4, message = "适用季节最多选择四项")
    private List<@Pattern(regexp = "春|夏|秋|冬", message = "适用季节只能为春、夏、秋、冬") String> season;

    /**
     * 购买日期
     */
    private LocalDate purchaseDate;

    /**
     * 购入价格
     */
    private BigDecimal purchasePrice;

    /**
     * 图片文件ID
     */
    @Pattern(regexp = AttachmentKey.PATTERN)
    private String fileId;

    /**
     * 尺码
     */
    private String size;

    /**
     * 备注
     */
    private String remark;

    public void setCategoryId(Long categoryId) {
        this.categoryId = provided("categoryId", categoryId);
    }

    public void setColor(String color) {
        this.color = provided("color", color);
    }

    public void setBrand(String brand) {
        this.brand = provided("brand", brand);
    }

    public void setSeason(List<String> season) {
        this.season = provided("season", season);
    }

    public void setPurchaseDate(LocalDate purchaseDate) {
        this.purchaseDate = provided("purchaseDate", purchaseDate);
    }

    public void setPurchasePrice(BigDecimal purchasePrice) {
        this.purchasePrice = provided("purchasePrice", purchasePrice);
    }

    public void setFileId(String fileId) {
        this.fileId = provided("fileId", fileId);
    }

    public void setSize(String size) {
        this.size = provided("size", size);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }
}
