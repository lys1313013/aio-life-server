package top.aiolife.record.service.achievement;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AchievementCatalogTest {
    @Test
    void catalog_每项有独立的透明徽章和有效的条件() throws Exception {
        assertEquals(168, AchievementCatalog.all().size());
        assertEquals(
                6,
                AchievementCatalog.all().stream()
                        .filter(AchievementDefinition::hidden)
                        .count());
        var names = new HashSet<String>();
        var art = new HashSet<Integer>();
        for (int i = 1; i <= AchievementCatalog.all().size(); i++) {
            String code = String.format(Locale.ROOT, "%02d", i);
            var entry = AchievementCatalog.get(code);
            assertNotNull(entry, code);
            assertTrue(names.add(entry.name()), code);
            assertTrue(
                    entry.target() > 0
                            && !entry.condition().isBlank()
                            && !entry.unit().isBlank(),
                    code);
            assertEquals((i >= 63 && i <= 66) || i == 159 || i == 168, entry.hidden());
            assertEquals(i >= 75 && i <= 150, entry.platform() != null);
            if (i >= 151 && i <= 159) {
                assertEquals(List.of("/wardrobe"), entry.menuPaths());
            }
            if (i >= 160 && i <= 168) {
                assertEquals(List.of("/my-hub/device"), entry.menuPaths());
            }
            if (entry.platform() == null) {
                assertTrue(!entry.menuPaths().isEmpty(), code);
            }
            try (var in = new ClassPathResource("achievements/badges/" + code + ".png").getInputStream()) {
                var image = ImageIO.read(in);
                assertEquals(300, image.getHeight());
                assertEquals(300, image.getWidth());
                assertTrue(image.getColorModel().hasAlpha(), code);
                assertEquals(0, image.getRGB(0, 0) >>> 24);
                int[] pixels = image.getRGB(0, 0, 300, 300, null, 0, 300);
                assertTrue(
                        IntStream.of(pixels)
                                        .filter(pixel -> (pixel >>> 24) >= 128)
                                        .count()
                                > 12000,
                        code);
                assertTrue(art.add(Arrays.hashCode(pixels)), code);
            }
        }
    }

    @Test
    void catalog_两套榜单均按进度展示六个独立节点() {
        for (String category : List.of("阅读", "影视")) {
            assertEquals(
                    List.of(1, 10, 25, 50, 100, 250),
                    AchievementCatalog.all().stream()
                            .filter(item -> item.category().equals(category)
                                    && item.condition().contains("Top 250"))
                            .map(AchievementDefinition::target)
                            .toList());
        }
    }
}
