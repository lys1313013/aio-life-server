package top.aiolife.wardrobe.pojo.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 衣物 VO
 */
@Data
public class WardrobeItemVO {

    private Long id;

    private String name;

    /** 是否固定到首页：0=否，1=是。 */
    private Integer isPinned;

    /** 喜爱度：0=未评分，1至5表示红心数量。 */
    private Integer rating;

    /** 衣物状态：1=使用中，4=吃灰中，2=已损坏，3=已送人。 */
    private String status;

    private Long categoryId;

    private String categoryName;

    private String color;

    private String brand;

    private List<String> season;

    private LocalDate purchaseDate;

    private BigDecimal purchasePrice;

    private String fileId;

    private String size;

    private String remark;

    private LocalDateTime createTime;
}
