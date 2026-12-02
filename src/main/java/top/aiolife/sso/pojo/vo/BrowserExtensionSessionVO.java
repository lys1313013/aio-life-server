package top.aiolife.sso.pojo.vo;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public class BrowserExtensionSessionVO {
    private final Long userId;
    private final String displayName;
    private final String accessToken;
    private final String refreshToken;
    private final int expiresIn;
}
