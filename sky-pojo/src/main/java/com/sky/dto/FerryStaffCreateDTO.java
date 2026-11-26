package com.sky.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiModel(description = "管理员新增工作人员的信息")
public class FerryStaffCreateDTO extends FerryRegistrationDTO {
    @ApiModelProperty("用户角色，管理员为 ADMIN，售票员为 CLERK")
    private FerryRole role;
}
