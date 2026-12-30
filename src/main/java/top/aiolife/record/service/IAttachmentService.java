package top.aiolife.record.service;

import com.baomidou.mybatisplus.extension.service.IService;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.web.multipart.MultipartFile;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.vo.AttachmentVO;

public interface IAttachmentService extends IService<AttachmentEntity> {

    /** 仅按对外 UUIDv4 标识定位附件；内部主键不作为业务接口参数。 */
    AttachmentEntity getByKey(String fileKey);

    /**
     * 上传并保存文件记录
     *
     * @param file       文件对象
     * @param bizType    业务类型
     * @return 文件信息
     */
    AttachmentVO upload(MultipartFile file, AttachmentBizType bizType);

    /**
     * 绑定业务记录 ID
     *
     * @param fileIds 文件ID列表
     * @param bizType 业务类型
     * @param bizId   业务ID
     */
    void bindBizId(List<String> fileIds, String bizType, Long bizId);

    /**
     * 根据业务查询文件列表
     *
     * @param bizType 业务类型
     * @param bizId   业务ID
     * @return 文件列表VO
     */
    List<AttachmentVO> getByBiz(String bizType, Long bizId);

    /** 按当前页的业务 ID 分组读取用户附件，各组按展示顺序排列。 */
    Map<Long, List<AttachmentVO>> getByBizIds(long userId, String bizType, List<Long> bizIds);

    /** 仅对已经鉴权的记录，按业务 ID 和对应作者批量读取附件。 */
    Map<Long, List<AttachmentVO>> getFilesByOwners(String bizType, Map<Long, Long> owners);

    /**
     * 从白名单豆瓣 CDN 的 HTTPS URL 下载阅读/观影封面，不跟随重定向。
     * 自定义封面使用 upload，保存业务记录时将返回的 fileId 绑定至 file.biz_type/biz_id。
     *
     * @param imageUrl 图片 URL
     * @param bizType  业务类型
     * @return 文件信息
     */
    default AttachmentVO uploadFromUrl(String imageUrl, AttachmentBizType bizType) {
        return prepareCover(imageUrl, bizType).get();
    }

    /** 事务外准备共享来源，调用返回函数时才创建个人附件，参与调用方的写入事务。 */
    Supplier<AttachmentVO> prepareCover(String imageUrl, AttachmentBizType bizType);

    /**
     * 将 Entity 转换为 VO
     */
    AttachmentVO toVO(AttachmentEntity entity);
}
