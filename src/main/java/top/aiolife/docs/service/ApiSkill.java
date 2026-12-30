package top.aiolife.docs.service;

import cn.hutool.crypto.digest.DigestUtil;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** HTTP、MCP 资源及技能清单共用启动时加载的文件，摘要覆盖原始 UTF-8 字节。 */
@Component
public final class ApiSkill {
    public static final String NAME = "aio-life-api";
    public static final String PATH = "/skills/" + NAME + "/SKILL.md";
    public static final String URI = "skill://" + NAME + "/SKILL.md";
    public static final String MIME_TYPE = "text/markdown";

    private final Resource resource;
    private final String text;
    private final Map<String, Object> frontmatter;
    private final String digest;
    private final long size;

    public ApiSkill() throws IOException {
        byte[] bytes = new ClassPathResource(PATH).getContentAsByteArray();
        resource = new ByteArrayResource(bytes);
        text = StandardCharsets.UTF_8
                .newDecoder()
                .decode(ByteBuffer.wrap(bytes))
                .toString();
        digest = "sha256:" + DigestUtil.sha256Hex(bytes);
        size = bytes.length;
        var header = Pattern.compile("\\A---\\R(.*?)^---(?:\\R|\\z)", Pattern.MULTILINE | Pattern.DOTALL)
                .matcher(text);
        if (!header.find()) {
            throw new IllegalStateException("SKILL.md 缺少 YAML 元数据");
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Map<String, Object> fields = new Yaml(new SafeConstructor(options)).load(header.group(1));
        if (fields == null
                || !NAME.equals(fields.get("name"))
                || !(fields.get("description") instanceof String description)
                || description.isBlank()) {
            throw new IllegalStateException("SKILL.md 名称与目录不匹配或缺少描述");
        }
        frontmatter = Map.copyOf(fields);
    }

    public Resource resource() {
        return resource;
    }

    public String text() {
        return text;
    }

    public String description() {
        return (String) frontmatter.get("description");
    }

    public Map<String, Object> frontmatter() {
        return frontmatter;
    }

    public String digest() {
        return digest;
    }

    public long size() {
        return size;
    }
}
