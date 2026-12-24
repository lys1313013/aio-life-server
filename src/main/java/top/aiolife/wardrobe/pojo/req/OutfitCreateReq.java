package top.aiolife.wardrobe.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class OutfitCreateReq extends OutfitFields {
    @NotNull
    @Size(min = 1)
    @Valid
    private List<@NotNull OutfitItemReq> items;
}
