package top.aiolife.support;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.filter.SaTokenContextFilterForJakartaServlet;
import cn.dev33.satoken.fun.strategy.SaCreateSaRequestFunction;
import cn.dev33.satoken.fun.strategy.SaCreateSaResponseFunction;
import cn.dev33.satoken.fun.strategy.SaCreateSaStorageFunction;
import cn.dev33.satoken.fun.strategy.SaRouteMatchFunction;
import cn.dev33.satoken.spring.SaTokenContextRegister;
import cn.dev33.satoken.strategy.SaStrategy;
import java.util.Objects;

/** 独立 MockMvc 不执行 starter 自动装配，按生产配置注册请求上下文，结束后恢复全局策略。 */
public final class SaTokenServletFixture implements AutoCloseable {
    private final SaTokenContext context = SaManager.getSaTokenContext();
    private final SaRouteMatchFunction matcher = SaStrategy.instance.routeMatcher;
    private final SaCreateSaRequestFunction request = SaStrategy.instance.createSaRequest;
    private final SaCreateSaResponseFunction response = SaStrategy.instance.createSaResponse;
    private final SaCreateSaStorageFunction storage = SaStrategy.instance.createSaStorage;

    public SaTokenContextFilterForJakartaServlet install() {
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        return Objects.requireNonNull(
                new SaTokenContextRegister().saTokenContextFilterForServlet().getFilter());
    }

    @Override
    public void close() {
        SaStrategy.instance.routeMatcher = matcher;
        SaStrategy.instance.createSaRequest = request;
        SaStrategy.instance.createSaResponse = response;
        SaStrategy.instance.createSaStorage = storage;
        SaManager.setSaTokenContext(context);
    }
}
