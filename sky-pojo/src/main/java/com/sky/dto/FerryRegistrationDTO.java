package com.sky.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiModel(description = "乘客注册信息")
public class FerryRegistrationDTO {
    @ApiModelProperty("用户名")
    private String username;
    @ApiModelProperty("登录密码，长度为 8 至 128 个字符")
    private String password;
    @ApiModelProperty("姓名")
    private String realName;
    @ApiModelProperty("手机号")
    private String mobile;
    @ApiModelProperty("身份证号")
    private String identityNo;
}
