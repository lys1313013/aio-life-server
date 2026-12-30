package top.aiolife.record.service;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.exc.InvalidNullException;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.CbtiConfig;
import top.aiolife.config.JsonConfig;
import top.aiolife.config.MinioConfig;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.lock.StorageObjectLock;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.api.CbtiAdminController;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.mapper.ICbtiPersonalityMapper;
import top.aiolife.record.mapper.ICbtiResultMapper;
import top.aiolife.record.mapper.PublicImageMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.req.CbtiPersonalitySaveReq;
import top.aiolife.record.service.impl.CbtiServiceImpl;
import top.aiolife.support.AttachmentDatabaseFixture;
import top.aiolife.system.mapper.StorageObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static top.aiolife.support.ImageFixtures.image;

/** 真实 PostgreSQL、Mapper 和事务，隔离对象存储及 Redis。 */
class CbtiPersonalityImageIntegrationTest extends AttachmentDatabaseFixture {
    private static final String IMAGE_TYPE = AttachmentBizType.CBTI_PERSONALITY.getBizType();
    private static final long SUDO = 1L;
    private static final long JAVA = 2L;
    private static final long ADMIN = 42L;
    private CbtiAdminController controller;

    @BeforeEach
    void 设置人格夹具() {
        jdbc.execute("TRUNCATE cbti_personality");
        jdbc.update(
                "INSERT INTO cbti_personality(id,code,name) VALUES (?,'SUDO','SUDO'), (?,'JAVA','JAVA')", SUDO, JAVA);
        var minio = new MinioUtil();
        ReflectionTestUtils.setField(minio, "serveBaseUrl", "http://fixture.test/api");
        var storage = proxy(new VideoCoverStorage(
                mapper(StorageObjectMapper.class),
                mock(StorageObjectLock.class),
                mock(MinioUtil.class),
                new MinioConfig()));
        var service = proxy(new CbtiServiceImpl(
                mapper(ICbtiPersonalityMapper.class),
                mapper(ICbtiResultMapper.class),
                mapper(IAttachmentMapper.class),
                storage,
                JsonMapper.builderWithJackson2Defaults().build(),
                minio,
                new CbtiConfig()));
        controller = new CbtiAdminController(service);
    }

    @AfterEach
    void 清理人格夹具() {
        jdbc.update("DELETE FROM cbti_personality WHERE id IN (?, ?)", SUDO, JAVA);
    }

    @Test
    void 更新人格保留省略字段并区分空集合显式清空与关闭开关() throws Exception {
        jdbc.update("""
                UPDATE cbti_personality SET is_special=1, motto='格言', spirit='精神',
                    strengths='["优势"]'::jsonb, weaknesses='["弱点"]'::jsonb WHERE id=?
                """, SUDO);
        var json = JsonConfig.apiMapper();
        var change = json.readValue("""
                {"name":"新名字","vector":[0,0,0,0,0,0,0,0,0,0,0,0,0,0,0],"motto":null}
                """, CbtiPersonalitySaveReq.class);
        var updated = controller.update("42", "1", change).getData();
        assertEquals("SUDO", updated.getCode());
        assertTrue(updated.getIsSpecial());
        assertNull(updated.getMotto());
        assertEquals("精神", updated.getSpirit());
        assertEquals(List.of("优势"), updated.getStrengths());

        change.setIsSpecial(false);
        change.setStrengths(List.of());
        change.setWeaknesses(null);
        var cleared = controller.update("42", "1", change).getData();
        assertFalse(cleared.getIsSpecial());
        assertEquals(List.of(), cleared.getStrengths());
        assertNull(cleared.getWeaknesses());
        assertThrows(
                InvalidNullException.class, () -> json.readValue("{\"isSpecial\":null}", CbtiPersonalitySaveReq.class));
    }

    @Test
    void 删除人格同时撤销图片访问且不影响其他人格() {
        upload("png", "image/png");
        var old = onlyImage(SUDO);
        assertTrue(controller.delete("42", "1").getData());
        assertNull(mapper(ICbtiPersonalityMapper.class).selectById(SUDO));
        assertNotNull(mapper(ICbtiPersonalityMapper.class).selectById(JAVA));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "SELECT count(*) FROM cbti_personality WHERE id=? AND is_deleted=1 AND update_user=?",
                        Integer.class,
                        SUDO,
                        ADMIN));
        assertNull(mapper(PublicImageMapper.class).selectPublished(old.getHashValue()));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "SELECT count(*) FROM attachment WHERE file_key=?::uuid AND is_deleted=1 AND is_public=0",
                        Integer.class,
                        old.getFileKey()));
        assertThrows(ApiException.class, () -> controller.delete("42", "1"));
    }

    @Test
    void 上传以系统归属保存并可公开读取() {
        String url = upload("png", "image/png");

        var uploaded = onlyImage(SUDO);
        assertEquals(ADMIN, uploaded.getCreateUser());
        assertEquals("http://fixture.test/api/f/" + uploaded.getHashValue() + ".png", url);
    }

    @Test
    void 初始化补齐内置图且重复执行保留已有图片() {
        upload("png", "image/png");
        String customKey = onlyImage(SUDO).getFileKey();

        assertTrue(controller.initImages().getData());
        var initialized = onlyImage(JAVA);
        assertNull(initialized.getCreateUser());
        assertEquals(customKey, onlyImage(SUDO).getFileKey());

        assertTrue(controller.initImages().getData());
        assertEquals(initialized.getFileKey(), onlyImage(JAVA).getFileKey());
    }

    @Test
    void 换图软删除旧附件并撤销其公开访问() {
        upload("png", "image/png");
        var old = onlyImage(SUDO);

        String replacementUrl = upload("jpg", "image/jpeg");

        var replacement = onlyImage(SUDO);
        assertNotEquals(old.getFileKey(), replacement.getFileKey());
        assertEquals("http://fixture.test/api/f/" + replacement.getHashValue() + ".jpg", replacementUrl);
        assertNull(mapper(PublicImageMapper.class).selectPublished(old.getHashValue()));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "SELECT count(*) FROM attachment WHERE file_key=?::uuid AND is_deleted=1 AND is_public=0",
                        Integer.class,
                        old.getFileKey()));
    }

    @Test
    void 数据库拒绝重复有效图和错误的附件归属() {
        upload("png", "image/png");
        var uploaded = onlyImage(SUDO);

        assertThrows(
                DuplicateKeyException.class,
                () -> insertAttachment(IMAGE_TYPE, SUDO, null, uploaded.getStorageObjectId()));
        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertAttachment(IMAGE_TYPE, JAVA, ADMIN, uploaded.getStorageObjectId()));
        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertAttachment("movie_cover", SUDO, null, uploaded.getStorageObjectId()));
        insertAttachment("bank_card_template_face", SUDO, null, uploaded.getStorageObjectId());
    }

    private String upload(String format, String contentType) {
        var file = new MockMultipartFile("file", "fixture." + format, contentType, image(format));
        return (String) controller
                .uploadImage(Long.toString(ADMIN), "SUDO", file)
                .getData()
                .get("imageUrl");
    }

    private AttachmentEntity onlyImage(long personalityId) {
        var bound = mapper(IAttachmentMapper.class).selectWithObjectByBiz(IMAGE_TYPE, List.of(personalityId));
        assertEquals(1, bound.size());
        var attachment = bound.getFirst();
        assertNull(attachment.getUserId());
        assertEquals(1, attachment.getIsPublic());
        var published = mapper(PublicImageMapper.class).selectPublished(attachment.getHashValue());
        assertNotNull(published);
        assertEquals(attachment.getStorageObjectId(), published.getId());
        return attachment;
    }

    private void insertAttachment(String type, long bizId, Long owner, long objectId) {
        jdbc.update("""
                INSERT INTO attachment(id,file_key,biz_type,biz_id,user_id,storage_object_id)
                VALUES (7,gen_random_uuid(),?,?,?,?)
                """, type, bizId, owner, objectId);
    }
}
