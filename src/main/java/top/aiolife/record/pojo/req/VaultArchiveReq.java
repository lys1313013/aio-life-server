package top.aiolife.record.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VaultArchiveReq {
    @NotBlank
    private String ownerId;
    @NotBlank
    private String wrappedKey;
    @NotNull
    @Valid
    private List<VaultArchiveRowReq> rows;
}
