package top.aiolife.system.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 不可变的物理对象，权限与用户归属由附件持有。 */
@Getter
@Setter
@ToString
@TableName("storage_object")
public class StorageObjectEntity extends BaseEntity {
    private String bucket;
    private String objectKey;
    private String contentHash;
    private Long fileSize;
    private String contentType;
    private Integer imageWidth;
    private Integer imageHeight;
}
