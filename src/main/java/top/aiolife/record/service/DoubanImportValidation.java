package top.aiolife.record.service;

import cn.hutool.core.util.StrUtil;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.DoubanImportMetadataReq;
import top.aiolife.record.pojo.vo.DoubanImportPreviewVO;

public final class DoubanImportValidation {
    private DoubanImportValidation() {}

    public static void validateMetadata(
            DoubanImportMetadataReq request,
            String expectedFormat,
            Long userId,
            IUserThirdPartyAccountService accounts,
            DoubanImportPreviewVO preview) {
        if (!expectedFormat.equals(request.getFormat())) {
            preview.addError(0, "文件 format 必须为 " + expectedFormat);
        }
        if (request.getVersion() == null || request.getVersion() != 1) {
            preview.addError(0, "仅支持 version=1 的导入文件");
        }
        if (!"douban".equals(request.getSource())) {
            preview.addError(0, "文件 source 必须为 douban");
        }
        UserThirdPartyAccountEntity binding = accounts.getBindByUserIdAndPlatform(userId, "douban");
        if (binding == null || StrUtil.isBlank(binding.getPlatformUsername())) {
            preview.addError(0, "请先在账号绑定中绑定豆瓣账号 ID");
        } else if (StrUtil.isBlank(request.getDoubanUserId())
                || !binding.getPlatformUsername()
                        .trim()
                        .equals(request.getDoubanUserId().trim())) {
            preview.addError(0, "导出文件的豆瓣账号 ID 与当前绑定账号不一致");
        }
    }
}
