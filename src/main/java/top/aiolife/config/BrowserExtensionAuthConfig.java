package top.aiolife.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import top.aiolife.sso.interceptor.BrowserExtensionAuthInterceptor;

@Configuration
@RequiredArgsConstructor
public class BrowserExtensionAuthConfig implements WebMvcConfigurer {
    private final BrowserExtensionAuthInterceptor interceptor;

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/**").order(-1);
    }
}
