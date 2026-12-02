package top.aiolife.sso.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BrowserExtensionRefreshReq {
    @NotBlank
    @Pattern(regexp = "aer-[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{43}")
    private String refreshToken;
}
