package top.aiolife.docs.mcp;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Base64;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

/** 单文件随本次 RPC 传递，后续仍由业务上传服务校验类型、归属及用途。 */
record ApiUpload(String name, String contentType, byte[] bytes) implements MultipartFile {
    static ApiUpload decode(ApiTools.Upload input) {
        if (input == null
                || input.name() == null
                || input.name().isBlank()
                || input.contentType() == null
                || input.name().length() > 255
                || input.name().matches("(?s).*[\\p{Cntrl}/\\\\].*")
                || input.base64() == null
                || input.base64().length() > (ApiResponseBuffer.FILE_LIMIT + 2) / 3 * 4) {
            throw new IllegalArgumentException("请提供有效的单文件 name、contentType 和 base64，最多 1 MiB");
        }
        byte[] bytes = Base64.getDecoder().decode(input.base64());
        if (bytes.length == 0 || bytes.length > ApiResponseBuffer.FILE_LIMIT) {
            throw new IllegalArgumentException("上传文件不能为空且最多 1 MiB");
        }
        return new ApiUpload(
                input.name(), MediaType.parseMediaType(input.contentType()).toString(), bytes);
    }

    @Override
    public String getName() {
        return "file";
    }

    @Override
    public String getOriginalFilename() {
        return name;
    }

    @Override
    public String getContentType() {
        return contentType;
    }

    @Override
    public boolean isEmpty() {
        return bytes.length == 0;
    }

    @Override
    public long getSize() {
        return bytes.length;
    }

    @Override
    public byte[] getBytes() {
        return bytes.clone();
    }

    @Override
    public InputStream getInputStream() {
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public void transferTo(File destination) throws IOException {
        Files.write(destination.toPath(), bytes);
    }
}
