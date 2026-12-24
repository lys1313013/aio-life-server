package top.aiolife.record.pojo.vo;

import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VaultArchiveVO {
    private String ownerId;
    private String wrappedKey;
    private List<VaultArchiveRowVO> rows;
}
