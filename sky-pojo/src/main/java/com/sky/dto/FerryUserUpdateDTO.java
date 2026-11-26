package com.sky.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiModel(description = "用户资料更新信息")
public class FerryUserUpdateDTO extends FerryProfileUpdateDTO {
    @ApiModelProperty("身份证号")
    private String identityNo;
}
