package top.aiolife.database;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.household.pojo.query.HouseholdQuery;
import top.aiolife.household.pojo.vo.HouseholdItemVO;
import top.aiolife.household.service.HouseholdService;
import top.aiolife.membership.pojo.vo.MembershipVO;
import top.aiolife.membership.service.MembershipProviderService;
import top.aiolife.membership.service.MembershipRecordWriteService;
import top.aiolife.record.enums.DeviceSort;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.query.DeviceQuery;
import top.aiolife.record.service.IDeviceService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.impl.DeviceServiceImpl;
import top.aiolife.support.PostgresFixture;
import top.aiolife.wardrobe.enums.WardrobeSort;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemVO;
import top.aiolife.wardrobe.service.IWardrobeItemService;
import top.aiolife.wardrobe.service.impl.WardrobeItemServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ActiveProfiles("test")
@SpringBootTest(
        classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import({
    DeviceServiceImpl.class,
    WardrobeItemServiceImpl.class,
    MembershipRecordWriteService.class,
    HouseholdService.class
})
@Transactional
class ItemOrderIntegrationTest {
    @DynamicPropertySource
    static void isolated(DynamicPropertyRegistry properties) throws IOException {
        PostgresFixture.register(properties);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    IDeviceService devices;

    @Autowired
    IWardrobeItemService wardrobe;

    @Autowired
    MembershipRecordWriteService members;

    @Autowired
    HouseholdService household;

    @MockitoBean
    RecordImageService images;

    @MockitoBean
    UserDictDataService dictionaries;

    @MockitoBean
    MembershipProviderService providers;

    @Test
    void 设备跨页拖动保留隐藏记录和固定分组且新增优先不随购买日漂移() throws Exception {
        jdbc.execute("""
                INSERT INTO device(id,user_id,name,purchase_date,is_pinned,purchase_price) VALUES
                  (1,8,'固定','2020-01-01',1,1),(2,8,'甲','2026-05-01',0,2),
                  (3,8,'隐藏','2026-04-01',0,3),(9007199254740993,8,'乙',NULL,0,4)
                """);
        var query = new DeviceQuery();
        assertEquals(
                2L, devices.pageForUser(8, query, 1, 2).getItems().getLast().getId());
        var move = JsonConfig.apiMapper().readValue("""
                {"id":"9007199254740993","targetId":"2","after":false}
                """, ItemMoveReq.class);
        var ids = List.of("1", "9007199254740993", "2", "3");
        assertEquals(ids, devices.move(8, move));
        assertEquals(ids, devices.move(8, move));
        assertEquals(
                9007199254740993L,
                devices.pageForUser(8, query, 1, 2).getItems().getLast().getId());
        assertEquals(
                List.of(2L, 3L),
                devices.pageForUser(8, query, 2, 2).getItems().stream()
                        .map(DeviceEntity::getId)
                        .toList());
        query.setSort(DeviceSort.PRICE_ASC);
        assertEquals(
                2L, devices.pageForUser(8, query, 1, 2).getItems().getLast().getId());
        jdbc.execute("UPDATE device SET purchase_date = '2027-01-01' WHERE id = 3");
        jdbc.execute(
                "INSERT INTO device(id,user_id,name,purchase_date) VALUES (5,8,'新增1','2026-01-01'),(6,8,'新增2',NULL)");
        assertEquals(
                List.of(1L, 6L, 5L, 9007199254740993L, 2L, 3L),
                devices.pageForUser(8, null, 1, 20).getItems().stream()
                        .map(DeviceEntity::getId)
                        .toList());
        assertEquals(
                List.of("1", "2", "6", "5", "9007199254740993", "3"),
                devices.move(8, new ItemMoveReq(2L, 1L, true, 1)));
        assertEquals(1, devices.getOwnedOrNull(8, 2).getIsPinned());
        devices.move(8, new ItemMoveReq(2L, 6L, false, 0));
        assertEquals(0, devices.getOwnedOrNull(8, 2).getIsPinned());
        assertEquals(1, devices.getOwnedOrNull(8, 1).getIsPinned());
    }

    @Test
    void 衣物按创建时间初始化且临时排序不改保存顺序() {
        jdbc.execute("""
                INSERT INTO wardrobe_item(id,user_id,name,create_time,rating,is_pinned) VALUES
                  (1,8,'上衣','2026-02-01',5,1),(2,8,'外套','2026-03-01',2,1),
                  (3,8,'长裙','2026-05-01',5,0),(4,8,'短裙','2026-01-01',1,0)
                """);
        var query = new WardrobeItemQuery();
        assertEquals(
                List.of(2L, 1L, 3L, 4L),
                wardrobe.listItems(8L, query).getItems().stream()
                        .map(WardrobeItemVO::getId)
                        .toList());
        assertEquals(List.of("1", "2", "3", "4"), wardrobe.move(8, new ItemMoveReq(2L, 1L, true, null)));
        wardrobe.move(8, new ItemMoveReq(3L, 4L, true, null));
        query.setSort(WardrobeSort.RATING_DESC);
        assertEquals(
                List.of(1L, 2L, 3L, 4L),
                wardrobe.listItems(8L, query).getItems().stream()
                        .map(WardrobeItemVO::getId)
                        .toList());
        query.setSort(null);
        query.setPage(2);
        query.setPageSize(2);
        assertEquals(
                List.of(4L, 3L),
                wardrobe.listItems(8L, query).getItems().stream()
                        .map(WardrobeItemVO::getId)
                        .toList());
        assertEquals(List.of("2", "4", "1", "3"), wardrobe.move(8, new ItemMoveReq(1L, 3L, false, 0)));
        assertEquals(0, wardrobe.getItem(1L, 8L).getIsPinned());
        assertEquals(List.of("1", "2", "4", "3"), wardrobe.move(8, new ItemMoveReq(1L, 2L, false, 1)));
        assertEquals(1, wardrobe.getItem(1L, 8L).getIsPinned());
    }

    @Test
    void 订阅默认分组区分终生和过期且拖动后日期不再改变位置() {
        jdbc.execute("""
                INSERT INTO membership_record(id,user_id,name,billing_cycle,expiry_date,is_pinned) VALUES
                  (1,8,'过期','month',CURRENT_DATE-1,0),(2,8,'终生','lifetime',NULL,0),
                  (3,8,'有效','month',CURRENT_DATE+30,0),(4,8,'固定','month',CURRENT_DATE+20,1),
                  (5,8,'即将到期','month',CURRENT_DATE,0)
                """);
        assertEquals(
                List.of(4L, 5L, 3L, 2L, 1L),
                members.listVOs(8).stream().map(MembershipVO::getId).toList());
        assertEquals(List.of("4", "1", "5", "3", "2"), members.move(8, new ItemMoveReq(1L, 5L, false, null)));
        jdbc.execute("UPDATE membership_record SET expiry_date = CURRENT_DATE+60 WHERE id = 5");
        jdbc.execute("INSERT INTO membership_record(id,user_id,name,expiry_date) VALUES (6,8,'新增',CURRENT_DATE+90)");
        assertEquals(
                List.of(4L, 6L, 1L, 5L, 3L, 2L),
                members.listVOs(8).stream().map(MembershipVO::getId).toList());
        assertEquals(List.of("6", "1", "5", "3", "4", "2"), members.move(8, new ItemMoveReq(4L, 2L, false, 0)));
        assertEquals(0, members.getOwned(8, 4L).getIsPinned());
    }

    @Test
    void 订阅固定组内互换与边界跨组移动不丢失状态() {
        jdbc.execute("""
                INSERT INTO membership_record(id,user_id,name,expiry_date,is_pinned) VALUES
                (1,8,'甲',CURRENT_DATE+1,1),(2,8,'乙',CURRENT_DATE+2,1),(3,8,'丙',CURRENT_DATE+3,1),
                (4,8,'丁',CURRENT_DATE+4,0),(5,9,'他人',CURRENT_DATE,1)
                """);
        var ids = List.of("3", "1", "2", "4");
        assertEquals(ids, members.move(8, new ItemMoveReq(3L, 1L, false, 1)));
        assertEquals(ids, members.move(8, new ItemMoveReq(4L, 2L, true, 1)));
        assertEquals(1, members.getOwned(8, 4L).getIsPinned());
        assertEquals(ids, members.move(8, new ItemMoveReq(4L, null, false, 0)));
        assertEquals(0, members.getOwned(8, 4L).getIsPinned());
        assertEquals(ids, members.move(8, new ItemMoveReq(2L, 4L, false, 0)));
        assertEquals(
                List.of(1, 1, 0, 0),
                members.listVOs(8).stream().map(MembershipVO::getIsPinned).toList());
        assertThrows(IllegalArgumentException.class, () -> members.move(8, new ItemMoveReq(2L, 4L, true, 1)));
        assertThrows(IllegalArgumentException.class, () -> members.move(8, new ItemMoveReq(2L, 5L, false, 1)));
        assertThrows(IllegalArgumentException.class, () -> members.move(8, new ItemMoveReq(2L, null, true, null)));
    }

    @Test
    void 空的固定分组可以拖入唯一订阅也可以再拖出() {
        jdbc.execute("INSERT INTO membership_record(id,user_id,name,expiry_date) VALUES(1,8,'单条',CURRENT_DATE)");
        assertEquals(List.of("1"), members.move(8, new ItemMoveReq(1L, null, true, 1)));
        assertEquals(1, members.getOwned(8, 1L).getIsPinned());
        assertEquals(List.of("1"), members.move(8, new ItemMoveReq(1L, null, false, 0)));
        assertEquals(0, members.getOwned(8, 1L).getIsPinned());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 并发移动分批写入仍保留双方调整且不重号() throws Exception {
        jdbc.execute("""
                INSERT INTO household_item(id,user_id,name,status)
                SELECT n, 93, '用品' || n, 0 FROM generate_series(1001, 1501) n
                """);
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return household.move(93, new ItemMoveReq(1501L, 1500L, true, null));
            });
            var last = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return household.move(93, new ItemMoveReq(1001L, 1002L, false, null));
            });
            assertEquals(501, first.get(10, TimeUnit.SECONDS).size());
            assertEquals(501, last.get(10, TimeUnit.SECONDS).size());
        }
        assertEquals(List.of(1500L, 1501L, 1001L, 1002L), jdbc.queryForList("""
                SELECT id FROM household_item WHERE user_id = 93 AND sort_order IN (1,2,500,501) ORDER BY sort_order
                """, Long.class));
        assertEquals(501, jdbc.queryForObject("""
                SELECT COUNT(DISTINCT sort_order) FROM household_item WHERE user_id = 93 AND update_user = 93
                """, Integer.class));
    }

    @Test
    void 生活用品只更新本人有效记录并拒绝已删除或他人记录及自身() {
        jdbc.execute("""
                INSERT INTO household_item(id,user_id,name,status,is_deleted) VALUES
                  (1,8,'牙膏',0,0),(2,8,'纸巾',1,0),(3,8,'抽纸',1,0),(4,8,'已删',1,1),(5,9,'他人',1,0)
                """);
        assertThrows(IllegalArgumentException.class, () -> household.move(8, new ItemMoveReq(4L, 2L, false, null)));
        assertThrows(IllegalArgumentException.class, () -> household.move(8, new ItemMoveReq(2L, 5L, false, null)));
        assertThrows(IllegalArgumentException.class, () -> household.move(8, new ItemMoveReq(2L, 2L, true, null)));
        assertThrows(IllegalArgumentException.class, () -> household.move(8, new ItemMoveReq(1L, 2L, false, 1)));
        assertThrows(IllegalArgumentException.class, () -> household.move(8, new ItemMoveReq(1L, null, false, 0)));
        assertEquals(List.of("1", "3", "2"), household.move(8, new ItemMoveReq(1L, 3L, false, null)));
        var query = new CommonQuery<HouseholdQuery>();
        assertEquals(
                List.of(1L, 3L, 2L),
                household.page(8, query).getItems().stream()
                        .map(HouseholdItemVO::getId)
                        .toList());
        assertEquals(
                0, jdbc.queryForObject("SELECT SUM(sort_order) FROM household_item WHERE id IN (4,5)", Integer.class));
    }
}
