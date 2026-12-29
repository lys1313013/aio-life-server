package top.aiolife.record.provider;

import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;

/** 第三方概览暂不可用，单卡接口返回可重试的业务错误。 */
public final class CardUnavailableException extends ApiException {
    public CardUnavailableException() {
        super(ResponseCodeConst.COMMON_FAIL, "网络异常，请重试");
    }
}
