package top.aiolife.config;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.interceptor.SaInterceptor;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import top.aiolife.docs.service.ApiSkill;
import top.aiolife.record.api.HomeSceneController;
import top.aiolife.record.api.PublicImageController;
import top.aiolife.sso.api.BrowserExtensionAuthController;
import top.aiolife.sso.api.QrLoginController;
import top.aiolife.sso.api.WechatAuthController;
import top.aiolife.sso.api.WechatWebLoginController;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.BrowserExtensionAuthInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.query.QueryAccessController;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.sso.util.RequestLoginContext;

@Configuration
@RequiredArgsConstructor
public class SaTokenConfig implements WebMvcConfigurer {

    // Skill 只开放指定文件，不放行整个资源目录。
    private static final String[] PUBLIC_OPENAPI_PATHS = {
        "/v3/api-docs",
        "/v3/api-docs/*",
        "/v3/api-docs.yaml",
        "/v3/api-docs.yaml/*",
        "/docs/catalog",
        "/docs/operations",
        "/docs/operations/*",
        "/docs" + ApiSkill.PATH
    };

    // 仅内置品牌图片公开；图标清单及会员平台接口仍须登录。
    private static final String PUBLIC_MEMBERSHIP_ICON_PATH = "/membership/provider-icons/*";

    // 仅公开内置徽章 PNG，目录、用户进度和已读接口均需登录。
    private static final String BADGE_IMAGE = "/achievement-badges/*.png";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/achievement-badges/**")
                .addResourceLocations("classpath:/achievements/badges/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic());
    }

    private final ApiKeyInterceptor apiKeyInterceptor;
    private final SecondaryLockInterceptor secondaryLockInterceptor;
    private final UserLastActiveInterceptor userLastActiveInterceptor;
    private final AccountStatusGuard accountStatusGuard;

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        // API Key 拦截器，需在 Sa-Token 拦截器之前执行
        registry.addInterceptor(apiKeyInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(PUBLIC_OPENAPI_PATHS)
                .excludePathPatterns(PublicImageController.PATH, HomeSceneController.PATH)
                .excludePathPatterns(PUBLIC_MEMBERSHIP_ICON_PATH, BADGE_IMAGE)
                .excludePathPatterns(WechatAuthController.PUBLIC_PATHS)
                .excludePathPatterns(QrLoginController.PUBLIC_PATHS)
                .excludePathPatterns(BrowserExtensionAuthController.PUBLIC_PATHS)
                .excludePathPatterns(QueryAccessController.INTERNAL_EVALUATE_PATH)
                .excludePathPatterns(WechatWebLoginController.PUBLIC_PATHS)
                .excludePathPatterns(
                        "/auth/legal",
                        "/auth/login",
                        "/auth/register",
                        "/auth/sendEmailCode",
                        "/auth/sendResetPasswordCode",
                        "/auth/resetPassword",
                        "/actuator/**");

        // 注册 Sa-Token 拦截器
        registry.addInterceptor(new SaInterceptor(handle -> {
                    // CORS 预检请求直接放行
                    if (RequestMethod.OPTIONS
                            .name()
                            .equalsIgnoreCase(SaHolder.getRequest().getMethod())) {
                        return;
                    }
                    // API Key 和浏览器插件凭据已在各自的拦截器中完成验证。
                    if (Boolean.TRUE.equals(SaHolder.getStorage().get("IS_API_KEY_AUTH"))
                            || BrowserExtensionAuthInterceptor.authenticated()) {
                        return;
                    }
                    RequestLoginContext.checkLogin();
                    accountStatusGuard.requireActive(RequestLoginContext.requireUserId());
                }))
                .addPathPatterns("/**")
                .excludePathPatterns(PUBLIC_OPENAPI_PATHS)
                .excludePathPatterns(PublicImageController.PATH, HomeSceneController.PATH)
                .excludePathPatterns(PUBLIC_MEMBERSHIP_ICON_PATH, BADGE_IMAGE)
                .excludePathPatterns(WechatAuthController.PUBLIC_PATHS)
                .excludePathPatterns(QrLoginController.PUBLIC_PATHS)
                .excludePathPatterns(BrowserExtensionAuthController.PUBLIC_PATHS)
                .excludePathPatterns(QueryAccessController.INTERNAL_EVALUATE_PATH)
                .excludePathPatterns(WechatWebLoginController.PUBLIC_PATHS)
                .excludePathPatterns(
                        "/auth/legal",
                        "/auth/login",
                        "/auth/register",
                        "/auth/sendEmailCode",
                        "/auth/sendResetPasswordCode",
                        "/auth/resetPassword",
                        "/actuator/**",
                        "/file/preview/**",
                        "/file/download/**");

        // 消息中心的会话读取和操作遵循消息菜单锁，不影响其他页面的未读角标。
        registry.addInterceptor(secondaryLockInterceptor)
                .addPathPatterns(
                        "/dashboard/**",
                        "/home/sections/**",
                        "/mcp",
                        "/mcp/**",
                        "/statistics/admin/**",
                        "/goals/**",
                        "/daily-status-records",
                        "/daily-status-records/**",
                        "/message/conversations",
                        "/message/conversations/**");

        // 记录最后活跃时间（仅 Token 请求），需在 Sa-Token 校验通过后执行
        registry.addInterceptor(userLastActiveInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(PUBLIC_OPENAPI_PATHS)
                .excludePathPatterns(PublicImageController.PATH, HomeSceneController.PATH)
                .excludePathPatterns(PUBLIC_MEMBERSHIP_ICON_PATH, BADGE_IMAGE)
                .excludePathPatterns(WechatAuthController.PUBLIC_PATHS)
                .excludePathPatterns(QrLoginController.PUBLIC_PATHS)
                .excludePathPatterns(BrowserExtensionAuthController.PUBLIC_PATHS)
                .excludePathPatterns(QueryAccessController.INTERNAL_EVALUATE_PATH)
                .excludePathPatterns(WechatWebLoginController.PUBLIC_PATHS)
                .excludePathPatterns(
                        "/auth/legal",
                        "/auth/login",
                        "/auth/register",
                        "/auth/sendEmailCode",
                        "/auth/sendResetPasswordCode",
                        "/auth/resetPassword",
                        "/actuator/**",
                        "/file/preview/**",
                        "/file/download/**");
    }
}
