package top.aiolife.docs.mcp;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Locale;
import org.springframework.http.HttpHeaders;

/** 独立、限长的 MVC 响应。内部响应头、Cookie 和状态不能写到外层 JSON-RPC 或 SSE 流。 */
final class ApiResponseBuffer implements HttpServletResponse {
    static final int FILE_LIMIT = 1024 * 1024;
    private final int limit;
    private final HttpHeaders headers = new HttpHeaders();
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private int status = SC_OK;
    private boolean committed;
    private boolean overflow;
    private String encoding = StandardCharsets.UTF_8.name();
    private Locale locale = Locale.ROOT;
    private PrintWriter writer;
    private final ServletOutputStream output = new ServletOutputStream() {
        private void check(int length) throws IOException {
            if (length > limit - bytes.size()) {
                overflow = true;
                throw new IOException("响应超出 MCP 大小限制");
            }
        }

        @Override
        public void write(int b) throws IOException {
            check(1);
            bytes.write(b);
        }

        @Override
        public void write(byte[] b, int offset, int len) throws IOException {
            check(len);
            bytes.write(b, offset, len);
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            throw new UnsupportedOperationException();
        }
    };

    ApiResponseBuffer(boolean binary) {
        limit = binary ? FILE_LIMIT : 4 * FILE_LIMIT;
    }

    byte[] content() {
        if (writer != null) {
            writer.flush();
        }
        if (overflow) {
            throw new IllegalArgumentException("响应过大，请缩小查询范围或使用原业务入口。写入结果请先核对，勿重复提交");
        }
        return bytes.toByteArray();
    }

    @Override
    public ServletOutputStream getOutputStream() {
        return output;
    }

    @Override
    public PrintWriter getWriter() {
        if (writer == null) {
            writer = new PrintWriter(output, false, StandardCharsets.UTF_8);
        }
        return writer;
    }

    @Override
    public void setStatus(int value) {
        status = value;
    }

    @Override
    public int getStatus() {
        return status;
    }

    @Override
    public void sendError(int code) {
        resetBuffer();
        status = code;
        committed = true;
    }

    @Override
    public void sendError(int code, String message) {
        sendError(code);
    }

    @Override
    public void sendRedirect(String url, int code, boolean clear) {
        sendError(code);
    }

    @Override
    public void addCookie(Cookie cookie) {
        /* 不接收会话变更 */
    }

    @Override
    public String encodeURL(String url) {
        return url;
    }

    @Override
    public String encodeRedirectURL(String url) {
        return url;
    }

    @Override
    public String getContentType() {
        return getHeader(HttpHeaders.CONTENT_TYPE);
    }

    @Override
    public void setContentType(String type) {
        setHeader(HttpHeaders.CONTENT_TYPE, type);
    }

    @Override
    public void setContentLength(int len) {
        setContentLengthLong(len);
    }

    @Override
    public void setContentLengthLong(long len) {
        headers.setContentLength(len);
    }

    @Override
    public String getCharacterEncoding() {
        return encoding;
    }

    @Override
    public void setCharacterEncoding(String value) {
        encoding = value;
    }

    @Override
    public boolean containsHeader(String name) {
        return headers.containsHeader(name);
    }

    @Override
    public String getHeader(String name) {
        return headers.getFirst(name);
    }

    @Override
    public Collection<String> getHeaders(String name) {
        return headers.getOrEmpty(name);
    }

    @Override
    public Collection<String> getHeaderNames() {
        return headers.headerNames();
    }

    @Override
    public void setHeader(String name, String value) {
        if (value == null) {
            headers.remove(name);
        } else {
            headers.set(name, value);
        }
    }

    @Override
    public void addHeader(String name, String value) {
        headers.add(name, value);
    }

    @Override
    public void setDateHeader(String name, long date) {
        headers.setDate(name, date);
    }

    @Override
    public void addDateHeader(String name, long date) {
        headers.setDate(name, date);
    }

    @Override
    public void setIntHeader(String name, int value) {
        setHeader(name, Integer.toString(value));
    }

    @Override
    public void addIntHeader(String name, int value) {
        addHeader(name, Integer.toString(value));
    }

    @Override
    public void setBufferSize(int size) {
        /* 上限由服务端决定 */
    }

    @Override
    public int getBufferSize() {
        return limit;
    }

    @Override
    public void flushBuffer() {
        if (writer != null) {
            writer.flush();
        }
        committed = true;
    }

    @Override
    public boolean isCommitted() {
        return committed;
    }

    @Override
    public void resetBuffer() {
        if (committed) {
            throw new IllegalStateException();
        }
        bytes.reset();
    }

    @Override
    public void reset() {
        resetBuffer();
        headers.clear();
        status = SC_OK;
        writer = null;
    }

    @Override
    public Locale getLocale() {
        return locale;
    }

    @Override
    public void setLocale(Locale value) {
        locale = value;
    }
}
