package top.aiolife.sso.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BrowserExtensionExchangeReq {
    @NotBlank
    @Pattern(regexp = "[A-Za-z0-9_-]{43}")
    private String code;

    @NotBlank
    @Pattern(regexp = "[A-Za-z0-9_-]{43}")
    private String codeVerifier;
}
