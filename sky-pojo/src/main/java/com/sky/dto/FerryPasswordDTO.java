package com.sky.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiModel(description = "密码修改或重置信息")
public class FerryPasswordDTO {
    @ApiModelProperty("原密码，修改本人密码时必填")
    private String currentPassword;
    @ApiModelProperty("新密码，长度为 8 至 128 个字符")
    private String newPassword;
}
