package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VaultKeyReq {
    private String previousKey;

    @NotBlank
    private String wrappedKey;
}
