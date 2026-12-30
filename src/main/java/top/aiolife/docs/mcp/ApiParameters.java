package top.aiolife.docs.mcp;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.JsonNode;
import top.aiolife.docs.pojo.vo.DocumentationVO.OperationDetail;

import static java.nio.charset.StandardCharsets.UTF_8;

/** 在 Spring MVC 绑定前核对参数位置和类型，防止 Jackson 自动忽略未知字段或把数字 ID 转成字符串。 */
final class ApiParameters {
    private static final Pattern VARIABLE = Pattern.compile("\\{([^{}]+)}");
    private final JsonNode definition;
    private final JsonNode operation;

    ApiParameters(OperationDetail detail) {
        definition = detail.definition();
        operation = definition
                .path("paths")
                .path(detail.path())
                .path(detail.method().toLowerCase(Locale.ROOT));
    }

    String expand(String template, Map<String, Object> variables) {
        Set<String> used = new HashSet<>();
        String expanded = VARIABLE.matcher(template).replaceAll(match -> {
            String key = match.group(1);
            Object value = variables.get(key);
            if (!(value instanceof String text)
                    || text.isBlank()
                    || text.equals(".")
                    || text.equals("..")
                    || !text.matches("[\\p{L}\\p{N}._~-]+")) {
                throw new IllegalArgumentException("缺少或无效的路径参数 " + key + "，ID 必须为字符串");
            }
            used.add(key);
            return UriUtils.encodePathSegment(text, UTF_8);
        });
        if (!used.equals(variables.keySet())) {
            throw new IllegalArgumentException("路径参数与接口不匹配");
        }
        return expanded;
    }

    Map<String, String[]> query(Map<String, Object> supplied) {
        Map<String, String[]> result = new LinkedHashMap<>();
        Map<String, JsonNode> declared = new HashMap<>();
        for (var param : operation.path("parameters")) {
            if (!"query".equals(param.path("in").asString())) {
                continue;
            }
            String name = param.path("name").asString();
            if (param.path("required").asBoolean(false) && !supplied.containsKey(name)) {
                throw new IllegalArgumentException("缺少查询参数 " + name);
            }
            declared.put(name, param.path("schema"));
        }
        supplied.forEach((key, value) -> {
            var schema = declared.get(key);
            if (schema == null || value == null) {
                throw new IllegalArgumentException("未知或空查询参数 " + key);
            }
            validate(schema, value, "query." + key, 0);
            List<?> values = value instanceof List<?> list ? list : List.of(value);
            if (values.isEmpty()
                    || values.stream()
                            .anyMatch(v -> !(v instanceof String || v instanceof Number || v instanceof Boolean))) {
                throw new IllegalArgumentException("查询参数必须是标量或非空标量数组");
            }
            result.put(key, values.stream().map(Object::toString).toArray(String[]::new));
        });
        return result;
    }

    void checkBody(Object body) {
        var request = operation.path("requestBody");
        if (body == null) {
            if (request.path("required").asBoolean(false)) {
                throw new IllegalArgumentException("缺少 body");
            }
            return;
        }
        var schema = request.path("content").path("application/json").path("schema");
        if (schema.isMissingNode()) {
            throw new IllegalArgumentException("该操作不接受 JSON body");
        }
        validate(schema, body, "body", 0);
    }

    private void validate(JsonNode schema, Object value, String field, int depth) {
        if (depth > 48) {
            throw new IllegalArgumentException("参数嵌套过深");
        }
        if (value == null) {
            if (!schema.path("nullable").asBoolean(false)) {
                throw new IllegalArgumentException(field + " 不可为 null");
            }
            return;
        }
        if (schema.has("$ref")) {
            String ref = schema.path("$ref").asString();
            if (!ref.startsWith("#/components/schemas/")) {
                throw new IllegalArgumentException("不支持外部 Schema");
            }
            validate(definition.at(ref.substring(1)), value, field, depth + 1);
            return;
        }
        for (var base : schema.path("allOf")) {
            validate(base, value, field, depth + 1);
        }
        String type = schema.path("type").asString("");
        boolean valid = switch (type) {
            case "string" -> value instanceof String;
            case "integer" ->
                value instanceof Integer || value instanceof Long || value instanceof java.math.BigInteger;
            case "number" -> value instanceof Number;
            case "boolean" -> value instanceof Boolean;
            case "array" -> value instanceof List<?>;
            case "object" -> value instanceof Map<?, ?>;
            default -> true;
        };
        if (!valid) {
            throw new IllegalArgumentException(field + " 类型应为 " + type);
        }
        if (value instanceof Map<?, ?> object && schema.has("properties")) {
            var properties = schema.path("properties");
            for (var required : schema.path("required")) {
                if (!object.containsKey(required.asString())) {
                    throw new IllegalArgumentException("缺少 " + field + "." + required.asString());
                }
            }
            object.forEach((k, v) -> {
                String key = k.toString();
                if (!properties.has(key)) {
                    throw new IllegalArgumentException("未知字段 " + field + "." + key);
                }
                validate(properties.path(key), v, field + "." + key, depth + 1);
            });
        } else if (value instanceof List<?> list && schema.has("items")) {
            for (var item : list) {
                validate(schema.path("items"), item, field + "[]", depth + 1);
            }
        }
    }
}
