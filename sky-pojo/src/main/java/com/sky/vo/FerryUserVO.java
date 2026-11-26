package com.sky.vo;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiModel(description = "用户资料")
public class FerryUserVO {
    @ApiModelProperty("用户 ID")
    private Long id;
    @ApiModelProperty("用户名")
    private String username;
    @ApiModelProperty("姓名")
    private String realName;
    @ApiModelProperty("手机号")
    private String mobile;
    @ApiModelProperty("身份证号")
    private String identityNo;
    @ApiModelProperty("用户角色")
    private FerryRole role;
    @ApiModelProperty("是否启用")
    private boolean enabled;
}
