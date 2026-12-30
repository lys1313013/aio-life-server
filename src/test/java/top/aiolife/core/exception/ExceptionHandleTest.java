package top.aiolife.core.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.constant.ResponseCodeConst;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExceptionHandleTest {
    private final ExceptionHandle handler = new ExceptionHandle();

    @Test
    void 英文和空异常不透传且保留业务码与响应状态() {
        var api = handler.handleApiException(new ApiException(ResponseCodeConst.PARAM_FAIL, "invalid argument"));
        assertEquals(ResponseCodeConst.PARAM_FAIL, api.getCode());
        assertEquals("操作失败，请稍后重试", api.getMessage());
        var status = handler.handleResponseStatus(new ResponseStatusException(HttpStatus.CONFLICT, "conflict"));
        assertEquals(HttpStatus.CONFLICT, status.getStatusCode());
        assertEquals("请求未完成，请检查后重试", status.getBody().getMessage());
        assertEquals(
                "系统异常，请稍后重试",
                handler.handleException(new IllegalStateException()).getMessage());
        assertEquals(
                "系统异常，请稍后重试",
                handler.handleException(new RuntimeException("unexpected failure"))
                        .getMessage());
    }

    @Test
    void 保留含英文名称的中文业务提示() {
        var error = new ApiException(ResponseCodeConst.PARAM_FAIL, "ID 格式错误");
        assertEquals("ID 格式错误", handler.handleApiException(error).getMessage());
    }
}
