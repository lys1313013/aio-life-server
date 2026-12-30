package top.aiolife.core.exception;

import cn.dev33.satoken.exception.NotLoginException;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.exc.InvalidNullException;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.util.LogSafeException;

/**
 * 全局异常处理
 *
 * @author Lys
 * @date 2025/3/13
 */
@Slf4j
@RestControllerAdvice
public class ExceptionHandle {

    /** 保留含产品名、字段名的中文提示，避免直接展示框架的默认英文错误。 */
    private static String displayMessage(String message, String fallback) {
        return message != null
                        && message.codePoints()
                                .anyMatch(point -> Character.UnicodeScript.of(point) == Character.UnicodeScript.HAN)
                ? message
                : fallback;
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(e.getStatusCode())
                .headers(e.getHeaders())
                .body(ApiResponse.error(ResponseCodeConst.COMMON_FAIL, "请求方法不支持"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Object>> handleResponseStatus(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .headers(e.getHeaders())
                .body(ApiResponse.error(ResponseCodeConst.PARAM_FAIL, displayMessage(e.getReason(), "请求未完成，请检查后重试")));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ApiResponse<Object> handleNoResourceFound(NoResourceFoundException e) {
        String path = e.getResourcePath();
        log.warn("访问不存在的接口");
        // getResourcePath() 返回不带前导斜杠的路径，如 relationships/graph
        if (path != null && path.replaceFirst("^/", "").startsWith("relationships")) {
            return ApiResponse.error(
                    ResponseCodeConst.COMMON_FAIL, "关系图谱功能未启用，请确认后端已开启 Neo4j 配置（AIO_LIFE_NEO4J_ENABLED=true）后重试");
        }
        return ApiResponse.error(ResponseCodeConst.COMMON_FAIL, "请求的接口不存在：" + path);
    }

    @ExceptionHandler(SecondaryLockRequiredException.class)
    public ApiResponse<Object> handleSecondaryLock(SecondaryLockRequiredException e) {
        return ApiResponse.error(
                ResponseCodeConst.SECONDARY_LOCK_REQUIRED, e.getMessage(), Map.of("menuPath", e.getMenuPath()));
    }

    @ExceptionHandler(ApiException.class)
    public ApiResponse<Object> handleApiException(ApiException e) {
        log.warn("业务异常 code={} message={}", e.getCode(), e.getMessage());
        return ApiResponse.error(e.getCode(), displayMessage(e.getMessage(), "操作失败，请稍后重试"));
    }

    @ExceptionHandler(Exception.class)
    public ApiResponse<Object> handleException(Exception e) {
        log.error("接口调用异常", LogSafeException.withoutMessages(e));
        return ApiResponse.error(ResponseCodeConst.COMMON_FAIL, displayMessage(e.getMessage(), "系统异常，请稍后重试"));
    }

    /**
     * 数据库/SQL 异常兜底：日志仅保留异常类型和代码栈，不记录可能含参数值的 SQL 异常消息
     * <p>
     * MyBatis/Druid SQL 异常统一收敛到 {@link DataAccessException} 父类下，具体类型优先级高于兜底
     * {@link Exception}，故不会被其透传。
     */
    @ExceptionHandler(DataAccessException.class)
    public ApiResponse<Object> handleDataAccessException(DataAccessException e) {
        log.error("数据库异常", LogSafeException.withoutMessages(e));
        return ApiResponse.error(ResponseCodeConst.COMMON_FAIL, "系统异常，请稍后重试");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResponse<Object> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        var error = e.getBindingResult().getAllErrors().stream().findFirst().orElse(null);
        String message = error == null ? null : error.getDefaultMessage();
        log.warn("参数校验失败，错误数量={}", e.getBindingResult().getErrorCount());
        return ApiResponse.error(ResponseCodeConst.PARAM_FAIL, displayMessage(message, "参数校验失败"));
    }

    /** 输入绑定错误不透传 Jackson 原文，避免泄露请求内容或内部类型。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResponse<Object> handleUnreadableBody(HttpMessageNotReadableException e) {
        if (e.getMostSpecificCause() instanceof InvalidNullException invalid) {
            var property = invalid.getPropertyName();
            String name = property == null ? null : property.getSimpleName();
            String field = name == null || name.isBlank() ? "请求字段" : name;
            return ApiResponse.error(ResponseCodeConst.PARAM_FAIL, field + " 不能为 null");
        }
        return ApiResponse.error(ResponseCodeConst.PARAM_FAIL, "请求体格式错误，请检查字段类型和日期格式");
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ApiResponse<Object> handleRequestParameter(Exception e) {
        return ApiResponse.error(ResponseCodeConst.PARAM_FAIL, "请求参数缺失或格式错误");
    }

    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class})
    public ApiResponse<Object> handleConstraintViolation(Exception e) {
        return ApiResponse.error(ResponseCodeConst.PARAM_FAIL, "请求参数不符合约束");
    }

    /**
     * 配合前端实现token失效时弹回登录页
     *
     * @param ex
     * @author Lys
     * @date 2025/3/13
     */
    @ExceptionHandler({NotLoginException.class})
    public ResponseEntity<ApiResponse<Object>> handleUnauthorizedException(Exception ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error(HttpStatus.UNAUTHORIZED.value(), "登录已过期，请重新登录"));
    }
}
