package com.sky.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiModel(description = "用户列表查询条件")
public class FerryUserPageDTO {
    @ApiModelProperty("页码，从 1 开始")
    private int page = 1;
    @ApiModelProperty("每页记录数，默认为 20")
    private int pageSize = 20;
    @ApiModelProperty("用户名，支持模糊查询")
    private String username;
    @ApiModelProperty("姓名，支持模糊查询")
    private String realName;
    @ApiModelProperty("用户角色")
    private FerryRole role;
}
