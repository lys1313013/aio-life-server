package top.aiolife.record.service.achievement;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** 固定图鉴目录。展示顺序由资源定义，历史编号不随系列扩展重新排列。 */
public final class AchievementCatalog {
    private static final List<AchievementDefinition> ITEMS = load();
    private static final Map<String, AchievementDefinition> BY_CODE = ITEMS.stream()
            .collect(Collectors.toUnmodifiableMap(AchievementDefinition::code, Function.identity()));

    private AchievementCatalog() {}

    public static List<AchievementDefinition> all() {
        return ITEMS;
    }

    public static AchievementDefinition get(String code) {
        return code == null ? null : BY_CODE.get(code);
    }

    private static List<AchievementDefinition> load() {
        try (var in = new ClassPathResource("achievements/catalog.json").getInputStream()) {
            var mapper = JsonMapper.builderWithJackson2Defaults().build();
            return List.copyOf(mapper.readValue(in, new TypeReference<List<AchievementDefinition>>() {}));
        } catch (IOException | JacksonException ex) {
            throw new IllegalStateException("成就目录无法读取", ex);
        }
    }
}
