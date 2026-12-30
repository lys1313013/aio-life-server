package top.aiolife.database;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.system.mapper.HomeCardPreferenceMapper;
import top.aiolife.system.pojo.vo.MenuVisualsVO;
import top.aiolife.system.service.HomeCardPreferenceService;
import top.aiolife.system.service.MenuClient;
import top.aiolife.system.service.MenuVisualService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest(
        classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class HomeCardReminderPersistenceTest {
    @Autowired
    HomeCardPreferenceMapper cards;

    @Autowired
    JdbcTemplate db;

    @Test
    void 只扫描已选可见卡片且同一用户只出现一次() {
        long userId = 9081234567890123L;
        db.update("INSERT INTO sys_user(id, username, nickname) VALUES(?, ?, ?)", userId, "reminder_fixture", "测试");
        var visuals = mock(MenuVisualService.class);
        when(visuals.get(userId, MenuClient.WEB)).thenReturn(new MenuVisualsVO(List.of(), Map.of(), null));
        var preferences = new HomeCardPreferenceService(cards, visuals);
        preferences.toggle(userId, "overview.exercise", 1);
        assertTrue(cards.reminderRecipients(userId - 1).isEmpty());
        preferences.setReminder(userId, "overview.exercise", 1);
        preferences.setReminder(userId, "overview.read", 1);
        assertEquals(List.of(userId), cards.reminderRecipients(userId - 1));
        assertTrue(cards.reminderRecipients(userId).isEmpty());
        preferences.toggle(userId, "overview.exercise", 0);
        preferences.setReminder(userId, "overview.read", 0);
        assertTrue(cards.reminderRecipients(userId - 1).isEmpty());
        preferences.reset(userId);
        assertEquals(List.of(userId), cards.reminderRecipients(userId - 1));
    }
}
