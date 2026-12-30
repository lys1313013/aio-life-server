package top.aiolife.record.service;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import top.aiolife.record.mapper.HomeSectionMapper;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.support.AttachmentDatabaseFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 真实 PostgreSQL 检查接口投影不泄露内部主键，首页图片使用 file_key。 */
class AttachmentFileKeyIntegrationTest extends AttachmentDatabaseFixture {
    @Test
    void 同字节不同附件拥有独立标识且首页仅返回UUID() {
        if (!session.getConfiguration().hasMapper(HomeSectionMapper.class)) {
            session.getConfiguration().addMapper(HomeSectionMapper.class);
        }
        jdbc.execute("TRUNCATE device");
        jdbc.update(
                "INSERT INTO storage_object(id,bucket,object_key,content_hash,file_size,content_type) VALUES(11,'fixture','objects/aa/"
                        + "a".repeat(64) + ".png','" + "a".repeat(64) + "',68,'image/png')");
        var attachments = mapper(IAttachmentMapper.class);
        for (long business : List.of(101L, 102L)) {
            jdbc.update("INSERT INTO device(id,user_id,name,status,is_pinned) VALUES(?,42,'fixture','1',1)", business);
            var file = new AttachmentEntity();
            file.fillCreateCommonField(42L);
            file.setBizType("device_cover");
            file.setBizId(business);
            file.setStorageObjectId(11L);
            file.setIsPublic(0);
            String key = file.getFileKey();
            file.fillCreateCommonField(42L);
            assertEquals(key, file.getFileKey());
            attachments.insert(file);
            assertTrue(file.getId() > Integer.MAX_VALUE);
            assertEquals(file.getId(), attachments.selectWithObjectByKey(key).getId());
            assertEquals(4, UUID.fromString(key).version());
            assertEquals(key, attachments.selectWithObject(file.getId()).getFileKey());
        }
        var files = attachments.selectList(null);
        assertNotEquals(files.getFirst().getFileKey(), files.getLast().getFileKey());
        assertEquals(files.getFirst().getStorageObjectId(), files.getLast().getStorageObjectId());
        var home = mapper(HomeSectionMapper.class).pinnedDevices(42);
        assertEquals(2, home.size());
        assertTrue(home.stream()
                .allMatch(item -> files.stream().anyMatch(f -> f.getFileKey().equals(item.getFileId()))));
    }
}
