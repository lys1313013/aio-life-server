package top.aiolife.mcp.adapter;

import io.modelcontextprotocol.spec.McpSchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import top.aiolife.mcp.annotation.McpDescription;
import top.aiolife.mcp.annotation.McpTool;

/**
 * 依据方法参数、字段说明和校验约束构建 MCP SDK 工具定义。
 *
 * @author Lys
 * @date 2026/04/25
 */
@Component
public class McpToolSchemaAdapter {

    public McpSchema.Tool toMcpTool(Method method, McpTool metadata) {
        String name = method.getName();
        Map<String, Object> schemaMap;
        if (method.getParameterCount() == 0) {
            schemaMap = objectSchema(Map.of(), List.of(), false);
        } else {
            schemaMap = buildSchema(method.getGenericParameterTypes()[0]);
        }
        return McpSchema.Tool.builder(name, schemaMap)
                .title(name)
                .description(metadata.value())
                .annotations(new McpSchema.ToolAnnotations(
                        name, metadata.readOnly(), metadata.destructive(), false, false, null))
                .meta(Map.of())
                .build();
    }

    private Map<String, Object> buildSchema(Type type) {
        if (type instanceof GenericArrayType genericArrayType) {
            Map<String, Object> schema = new LinkedHashMap<>();
            schema.put("type", "array");
            schema.put("items", buildSchema(genericArrayType.getGenericComponentType()));
            return schema;
        }

        Class<?> rawClass = rawClass(type);
        if (rawClass == null) {
            return objectSchema(Map.of(), List.of(), true);
        }
        if (isIntegerType(rawClass)) {
            return primitiveSchema("integer");
        }
        if (isNumberType(rawClass)) {
            return primitiveSchema("number");
        }
        if (isBooleanType(rawClass)) {
            return primitiveSchema("boolean");
        }
        if (isStringLikeType(rawClass)) {
            return primitiveSchema("string");
        }
        if (rawClass.isEnum()) {
            Map<String, Object> schema = primitiveSchema("string");
            List<String> enumValues = new ArrayList<>();
            for (Object enumConstant : rawClass.getEnumConstants()) {
                enumValues.add(((Enum<?>) enumConstant).name());
            }
            schema.put("enum", enumValues);
            return schema;
        }
        if (rawClass.isArray()) {
            Map<String, Object> schema = new LinkedHashMap<>();
            schema.put("type", "array");
            schema.put("items", buildSchema(rawClass.getComponentType()));
            return schema;
        }
        if (Collection.class.isAssignableFrom(rawClass)) {
            Type itemType = Object.class;
            if (type instanceof ParameterizedType parameterizedType
                    && parameterizedType.getActualTypeArguments().length > 0) {
                itemType = parameterizedType.getActualTypeArguments()[0];
            }
            Map<String, Object> schema = new LinkedHashMap<>();
            schema.put("type", "array");
            schema.put("items", buildSchema(itemType));
            return schema;
        }
        if (Object.class.equals(rawClass)) {
            return new LinkedHashMap<>();
        }
        if (Map.class.isAssignableFrom(rawClass)) {
            return objectSchema(Map.of(), List.of(), true);
        }

        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (Field field : collectFields(rawClass)) {
            Map<String, Object> fieldSchema = buildSchema(field.getGenericType());
            McpDescription desc = field.getAnnotation(McpDescription.class);
            if (desc != null) {
                fieldSchema.put("description", desc.value());
            }
            Schema declared = field.getAnnotation(Schema.class);
            if (declared != null) {
                if (!declared.description().isBlank() && !fieldSchema.containsKey("description")) {
                    fieldSchema.put("description", declared.description());
                }
                if (declared.allowableValues().length > 0) {
                    fieldSchema.put(
                            "enum",
                            java.util.Arrays.stream(declared.allowableValues())
                                    .map(value -> "integer".equals(fieldSchema.get("type"))
                                            ? (Object) Integer.valueOf(value)
                                            : value)
                                    .toList());
                }
                if (!declared.defaultValue().isBlank() && !"##default".equals(declared.defaultValue())) {
                    fieldSchema.put(
                            "default",
                            "integer".equals(fieldSchema.get("type"))
                                    ? Integer.valueOf(declared.defaultValue())
                                    : declared.defaultValue());
                }
            }
            if (field.isAnnotationPresent(Min.class)) {
                fieldSchema.put("minimum", field.getAnnotation(Min.class).value());
            }
            if (field.isAnnotationPresent(Max.class)) {
                fieldSchema.put("maximum", field.getAnnotation(Max.class).value());
            }
            if (field.isAnnotationPresent(Pattern.class)) {
                fieldSchema.put("pattern", field.getAnnotation(Pattern.class).regexp());
            }
            if (field.isAnnotationPresent(NotBlank.class)) {
                fieldSchema.put("minLength", 1);
                fieldSchema.putIfAbsent("pattern", "\\S");
            }
            if (field.getType() == LocalDate.class) {
                fieldSchema.put("format", "date");
            }
            properties.put(field.getName(), fieldSchema);
            if (!fieldSchema.containsKey("default")
                    && (field.getType().isPrimitive()
                            || field.isAnnotationPresent(NotNull.class)
                            || field.isAnnotationPresent(NotBlank.class)
                            || field.isAnnotationPresent(NotEmpty.class))) {
                required.add(field.getName());
            }
        }
        return objectSchema(properties, required, false);
    }

    private List<Field> collectFields(Class<?> type) {
        LinkedHashMap<String, Field> fields = new LinkedHashMap<>();
        List<Class<?>> hierarchy = new ArrayList<>();
        Class<?> current = type;
        while (current != null && !Object.class.equals(current)) {
            hierarchy.add(0, current);
            current = current.getSuperclass();
        }
        for (Class<?> hierarchyType : hierarchy) {
            for (Field field : hierarchyType.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                fields.putIfAbsent(field.getName(), field);
            }
        }
        return new ArrayList<>(fields.values());
    }

    private Map<String, Object> primitiveSchema(String type) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", type);
        return schema;
    }

    private Map<String, Object> objectSchema(
            Map<String, Object> properties, List<String> required, boolean additionalProperties) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        schema.put("additionalProperties", additionalProperties);
        schema.put("definitions", Map.of());
        return schema;
    }

    private Class<?> rawClass(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterizedType) {
            Type rawType = parameterizedType.getRawType();
            if (rawType instanceof Class<?> clazz) {
                return clazz;
            }
        }
        return null;
    }

    private boolean isIntegerType(Class<?> type) {
        return type == byte.class
                || type == short.class
                || type == int.class
                || type == long.class
                || type == Byte.class
                || type == Short.class
                || type == Integer.class
                || type == Long.class;
    }

    private boolean isNumberType(Class<?> type) {
        return type == float.class
                || type == double.class
                || type == Float.class
                || type == Double.class
                || Number.class.isAssignableFrom(type);
    }

    private boolean isBooleanType(Class<?> type) {
        return type == boolean.class || type == Boolean.class;
    }

    private boolean isStringLikeType(Class<?> type) {
        return CharSequence.class.isAssignableFrom(type)
                || Date.class.isAssignableFrom(type)
                || LocalDate.class.isAssignableFrom(type)
                || LocalTime.class.isAssignableFrom(type)
                || LocalDateTime.class.isAssignableFrom(type)
                || OffsetDateTime.class.isAssignableFrom(type)
                || ZonedDateTime.class.isAssignableFrom(type)
                || Temporal.class.isAssignableFrom(type);
    }
}
