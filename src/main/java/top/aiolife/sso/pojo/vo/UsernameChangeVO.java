package top.aiolife.sso.pojo.vo;

/** 登录账号和北京时间自然年内的剩余修改次数。 */
public record UsernameChangeVO(String accountUsername, int year, int remainingChanges) {}
