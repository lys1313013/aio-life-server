package top.aiolife.record.service;

import jakarta.validation.Validation;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.mapper.HomeSectionMapper;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.pojo.req.DeviceCreateReq;
import top.aiolife.record.pojo.req.DeviceUpdateReq;
import top.aiolife.record.service.impl.DeviceServiceImpl;
import top.aiolife.support.AttachmentDatabaseFixture;
import top.aiolife.wardrobe.convertor.WardrobeApiConvertor;
import top.aiolife.wardrobe.mapper.WardrobeCategoryMapper;
import top.aiolife.wardrobe.mapper.WardrobeItemMapper;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;
import top.aiolife.wardrobe.pojo.req.WardrobeItemSaveReq;
import top.aiolife.wardrobe.service.impl.WardrobeItemServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ItemPreferencesTest extends AttachmentDatabaseFixture {
    @Test
    void 固定和喜爱度写入后列表详情与首页一致且支持独立清空() {
        var config = session.getConfiguration();
        for (var type : List.of(
                HomeSectionMapper.class, IDeviceMapper.class, WardrobeItemMapper.class, WardrobeCategoryMapper.class)) {
            if (!config.hasMapper(type)) {
                config.addMapper(type);
            }
        }
        long userId = 8123L;
        var images = mock(RecordImageService.class);
        var home = mapper(HomeSectionMapper.class);
        var wardrobe = new WardrobeItemServiceImpl(mapper(WardrobeCategoryMapper.class), images);
        ReflectionTestUtils.setField(wardrobe, "baseMapper", mapper(WardrobeItemMapper.class));
        var clothing = new WardrobeItemSaveReq();
        clothing.setName("外套");
        clothing.setIsPinned(1);
        clothing.setRating(5);
        clothing.setStatus("4");
        var req = WardrobeApiConvertor.INSTANCE.fromWardrobeItemSaveReq(clothing);
        wardrobe.saveItem(userId, req);
        var row = wardrobe.listItems(userId, new WardrobeItemQuery()).getItems().getFirst();
        assertEquals(1, row.getIsPinned());
        assertEquals("4", row.getStatus());
        assertEquals(5, home.pinnedGarments(userId).getFirst().getRating());
        req.setId(row.getId());
        req.setIsPinned(0);
        req.setStatus("3");
        wardrobe.updateItem(userId, req);
        assertTrue(home.pinnedGarments(userId).isEmpty());
        assertEquals("3", wardrobe.getItem(row.getId(), userId).getStatus());
        assertEquals(5, wardrobe.getItem(row.getId(), userId).getRating());

        var devices = new DeviceServiceImpl(images);
        ReflectionTestUtils.setField(devices, "baseMapper", mapper(IDeviceMapper.class));
        var create = new DeviceCreateReq();
        create.setName("耳机");
        create.setIsPinned(1);
        create.setRating(3);
        var converter = RecordApiConvertor.INSTANCE;
        var device = converter.fromDeviceCreateReq(create);
        assertTrue(devices.createForUser(userId, device));
        assertEquals(3, home.pinnedDevices(userId).getFirst().getRating());
        var update = new DeviceUpdateReq();
        update.setRating(0);
        assertTrue(devices.updateForUser(userId, device.getId(), update));
        assertEquals(0, home.pinnedDevices(userId).getFirst().getRating());
        update.setIsPinned(0);
        assertFalse(devices.updateForUser(userId + 1, device.getId(), update));
        assertEquals(
                1,
                converter
                        .toDeviceVO(devices.getOwnedOrNull(userId, device.getId()))
                        .getIsPinned());
        assertTrue(devices.updateForUser(userId, device.getId(), update));
        assertTrue(home.pinnedDevices(userId).isEmpty());
    }

    @Test
    void 衣物和设备请求拒绝非法状态与红心数量() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (String status : List.of("1", "2", "3", "4")) {
                assertTrue(validator
                        .validateValue(WardrobeItemSaveReq.class, "status", status)
                        .isEmpty());
            }
            for (String status : List.of("", "0", "5", "11")) {
                assertFalse(validator
                        .validateValue(WardrobeItemSaveReq.class, "status", status)
                        .isEmpty());
            }
            for (var type : List.of(DeviceCreateReq.class, DeviceUpdateReq.class, WardrobeItemSaveReq.class)) {
                assertFalse(validator.validateValue(type, "isPinned", 2).isEmpty());
                assertFalse(validator.validateValue(type, "rating", -1).isEmpty());
                assertFalse(validator.validateValue(type, "rating", 6).isEmpty());
                assertTrue(validator.validateValue(type, "rating", 0).isEmpty());
                assertTrue(validator.validateValue(type, "rating", 5).isEmpty());
            }
        }
    }
}
