package top.aiolife.bankcard.pojo.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BankCardTagReq(
        @NotBlank(message = "请输入标签名称") @Size(max = 20) String name,
        @Pattern(regexp = "#[0-9a-fA-F]{6}") String color,
        @NotNull @Min(0) @Max(1) Integer isEnabled) {}
