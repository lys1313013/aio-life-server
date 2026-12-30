package top.aiolife.docs.mcp;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import io.swagger.v3.core.util.PathUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentToken;
import top.aiolife.docs.pojo.vo.DocumentationVO.OperationDetail;
import top.aiolife.docs.pojo.vo.DocumentationVO.OperationSummary;
import top.aiolife.docs.service.DocumentationService;
import top.aiolife.sso.service.SecondaryLockPolicy;

/** 以 springdoc 的 operationId 定位契约，再与实际 MVC 映射求交集。只缓存路由，不缓存访问决定。 */
@Service
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", matchIfMissing = true)
public final class ApiOperationRegistry {
    private final DocumentationService documents;
    private final ObjectProvider<RequestMappingHandlerMapping> mappings;
    private volatile Map<String, Route> routes;

    ApiOperationRegistry(
            DocumentationService documents,
            @Qualifier("requestMappingHandlerMapping") ObjectProvider<RequestMappingHandlerMapping> mappings) {
        this.documents = documents;
        this.mappings = mappings;
    }

    record Route(
            HandlerMethod handler, String pattern, boolean admin, boolean upload, boolean binary, String restriction) {
        boolean visible(boolean isAdmin) {
            return restriction == null && (!admin || isAdmin);
        }

        String tool(String method) {
            if (restriction != null) {
                return null;
            }
            return method.equals("GET") ? "api_query" : "api_write";
        }
    }

    public record Summary(
            String operationId,
            String name,
            List<String> modules,
            String method,
            String path,
            String tool,
            String restriction,
            boolean admin,
            boolean upload,
            boolean binary) {}

    record Operation(Route route, OperationDetail detail) {}

    private Route route(String method, String path) {
        if (routes == null) {
            synchronized (this) {
                if (routes == null) {
                    routes = buildRoutes();
                }
            }
        }
        return routes.getOrDefault(method + " " + path, UNMAPPED);
    }

    private static final Route UNMAPPED = new Route(null, null, false, false, false, "未唯一匹配业务路由");

    private Map<String, Route> buildRoutes() {
        Map<String, Route> result = new HashMap<>();
        mappings.getObject().getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("top.aiolife.")) {
                return;
            }
            for (String pattern : mapping.getPatternValues()) {
                String path = PathUtils.parsePath(pattern.replace("{*", "{"), new LinkedHashMap<>());
                for (var method : mapping.getMethodsCondition().getMethods()) {
                    Route route = classify(handler, pattern, path, method.name());
                    result.merge(method + " " + path, route, (a, b) -> UNMAPPED);
                }
            }
        });
        return Map.copyOf(result);
    }

    private static final Set<String> SPECIAL = Set.of(
            "/auth",
            "/api-key",
            "/query",
            "/docs",
            "/password",
            "/userbinds",
            "/me/data-exports",
            "/system-config",
            "/system/storage",
            "/life-footprints/map/tencent-proxy");
    private static final Set<String> CREDENTIAL_ACTIONS =
            Set.of("/bank-cards/{id}/number", "/user-center", "/weread/connection");
    private static final Set<String> DOWNLOADS = Set.of(
            "/file/preview/{id}",
            "/file/download/{id}",
            "/assets/home-scenes/{version}/{theme}/{period}.webp",
            "/membership/provider-icons/{key}",
            "/f/{id}.{extension}",
            "/creative-works/{id}/cover",
            "/creative-works/{id}/ranking-cover",
            "/system/logs/{type}/export");

    private Route classify(HandlerMethod handler, String pattern, String path, String method) {
        boolean admin = AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), SaCheckRole.class)
                || handler.hasMethodAnnotation(SaCheckRole.class);
        var parameters = Arrays.asList(handler.getMethodParameters());
        boolean upload = parameters.stream().anyMatch(p -> p.getParameterType() == MultipartFile.class);
        boolean binary = DOWNLOADS.contains(path);
        String restriction = null;
        if (SecondaryLockPolicy.under(path, "/mcp")) {
            restriction = "不支持递归调用 MCP，请直接使用 tools/list 或 tools/call";
        } else if (SPECIAL.stream().anyMatch(prefix -> SecondaryLockPolicy.under(path, prefix))
                || path.equals("/life-footprints/map/config")
                || (!method.equals("GET") && CREDENTIAL_ACTIONS.contains(path))) {
            restriction = "认证、凭据或专用管理流程，请在应用内操作";
        } else if (parameters.stream()
                .anyMatch(p -> p.hasParameterAnnotation(RequestHeader.class)
                        || p.hasParameterAnnotation(CurrentToken.class))) {
            restriction = "需要独立的会话或授权头，请使用原业务入口";
        } else if (!Set.of("GET", "POST", "PUT", "DELETE").contains(method)
                || (!binary && handler.getMethod().getReturnType() != ApiResponse.class)) {
            restriction = "暂不支持此请求或响应类型";
        }
        return new Route(handler, pattern, admin, upload, binary, restriction);
    }

    Object search(HttpServletRequest request, ApiTools.Search input) {
        boolean admin = StpUtil.hasRole("admin");
        if (input.keyword().isBlank() && input.module().isBlank()) {
            var operations = documents.operations(request);
            var modules = documents.catalog(request).modules().stream()
                    .map(module -> {
                        int count = Math.toIntExact(operations.stream()
                                .filter(item -> item.modules().contains(module.id())
                                        && route(item.method(), item.path()).visible(admin))
                                .count());
                        return Map.of(
                                "id",
                                module.id(),
                                "name",
                                module.name(),
                                "description",
                                module.description(),
                                "count",
                                count);
                    })
                    .filter(module -> !module.get("count").equals(0))
                    .toList();
            return Map.of("modules", modules);
        }
        String keyword = switch (input.keyword().strip()) {
            case "衣柜", "衣橱" -> "衣物";
            case "待办" -> "任务";
            default -> input.keyword();
        };
        var page = documents.search(
                request,
                keyword,
                input.module(),
                String.valueOf(input.page()),
                String.valueOf(input.pageSize()),
                item -> route(item.method(), item.path()).visible(admin));
        return Map.of(
                "items",
                page.items().stream().map(this::summary).toList(),
                "total",
                Math.toIntExact(page.total()),
                "page",
                page.page(),
                "pageSize",
                page.pageSize());
    }

    /** 用于契约检查，包含管理员操作及专用流程，不注册为 HTTP 或 MCP 入口。 */
    public List<Summary> inventory(HttpServletRequest request) {
        return documents.operations(request).stream()
                .map(this::summary)
                .sorted(java.util.Comparator.comparing(Summary::operationId))
                .toList();
    }

    private Summary summary(OperationSummary item) {
        Route route = route(item.method(), item.path());
        return new Summary(
                item.operationId(),
                item.name(),
                item.modules(),
                item.method(),
                item.path(),
                route.tool(item.method()),
                route.restriction(),
                route.admin(),
                route.upload(),
                route.binary());
    }

    Operation resolve(HttpServletRequest request, String id) {
        var detail = documents.detail(request, id);
        var route = route(detail.method(), detail.path());
        if (!route.visible(route.admin() && StpUtil.hasRole("admin"))) {
            throw new IllegalArgumentException("未找到可用的操作");
        }
        return new Operation(route, detail);
    }
}
