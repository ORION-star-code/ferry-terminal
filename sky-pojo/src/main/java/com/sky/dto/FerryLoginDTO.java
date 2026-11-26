package com.sky.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiModel(description = "用户登录请求")
public class FerryLoginDTO {
    @ApiModelProperty("登录用户名")
    private String username;
    @ApiModelProperty("登录密码")
    private String password;
    @ApiModelProperty("是否记住登录，勾选后会话有效期为七天")
    private boolean rememberMe;
}
