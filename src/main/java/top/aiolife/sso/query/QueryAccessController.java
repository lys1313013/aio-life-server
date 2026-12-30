package top.aiolife.sso.query;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;

@RestController
@RequiredArgsConstructor
public class QueryAccessController {
    public static final String INTERNAL_EVALUATE_PATH = "/internal/query/access/evaluate";
    public static final String INTERNAL_CHECK_TOKEN_PATH = "/internal/query/access/check-token";
    private final QueryAccessService service;
    private final QueryAccessGuard guard;

    @ModelAttribute
    public void noCache(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @Operation(summary = "签发 Query 查询授权凭据", description = "仅支持登录会话，不接受 API Key。")
    @PostMapping("/query/access-token")
    public ApiResponse<QueryAccessModels.Issued> issue(
            @CurrentUserId String userId,
            @Valid @RequestBody QueryAccessModels.IssueRequest body,
            HttpServletRequest request) {
        String token = guard.requireSessionToken(request);
        return ApiResponse.success(service.issue(IdCodec.decode(userId), token, body.appId()));
    }

    @Operation(summary = "撤销 Query 查询授权")
    @DeleteMapping("/query/grants/{id}")
    public ApiResponse<Void> revoke(@CurrentUserId String userId, @PathVariable String id, HttpServletRequest request) {
        guard.requireSessionToken(request);
        service.revoke(IdCodec.decode(userId), id);
        return ApiResponse.success();
    }

    @Hidden
    @PostMapping(INTERNAL_EVALUATE_PATH)
    public ApiResponse<QueryAccessModels.Decision> evaluate(
            @RequestHeader(value = "X-AIO-Query-Service-Key", required = false) String serviceKey,
            @Valid @RequestBody QueryAccessModels.EvaluateRequest body) {
        return ApiResponse.success(service.evaluate(serviceKey, body));
    }

    // 不加入 SaTokenConfig 的排除列表：必须经过现有登录、API Key 和账号状态校验。
    @Hidden
    @PostMapping(INTERNAL_CHECK_TOKEN_PATH)
    public ApiResponse<QueryAccessModels.TokenDecision> checkToken(
            @CurrentUserId String userId,
            @RequestHeader(value = "X-AIO-Query-Service-Key", required = false) String serviceKey,
            @Valid @RequestBody QueryAccessModels.CheckTokenRequest body,
            HttpServletRequest request) {
        var credential = guard.requireQueryCredential(request);
        return ApiResponse.success(service.checkToken(
                serviceKey, IdCodec.decode(userId), credential.token(), credential.apiKey(), body.dataset()));
    }
}
