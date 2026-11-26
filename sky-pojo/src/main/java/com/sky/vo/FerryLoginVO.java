package com.sky.vo;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.Instant;

@Getter
@RequiredArgsConstructor
@ApiModel(description = "用户登录结果")
public class FerryLoginVO {
    @ApiModelProperty("用户 ID")
    private final Long id;
    @ApiModelProperty("用户名")
    private final String username;
    @ApiModelProperty("姓名")
    private final String realName;
    @ApiModelProperty("用户角色")
    private final FerryRole role;
    @ApiModelProperty("登录后跳转路径")
    private final String redirectPath;
    @ApiModelProperty("访问令牌")
    private final String token;
    @ApiModelProperty("令牌过期时间")
    private final Instant expiresAt;
}
