package top.aiolife.wardrobe.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class OutfitUpdateReq extends OutfitFields {
    @NotNull
    @Positive
    private Integer version;

    /** 省略保留，传入时为两种布局共用的完整有序选品。 */
    @JsonSetter(nulls = Nulls.FAIL)
    @Size(min = 1, message = "请至少选择一件衣物")
    @Valid
    private List<@NotNull OutfitItemReq> items;
}
