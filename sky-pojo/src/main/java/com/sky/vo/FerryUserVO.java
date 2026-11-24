package com.sky.vo;

import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FerryUserVO {
    private Long id;
    private String username;
    private String realName;
    private String mobile;
    private String identityNo;
    private FerryRole role;
    private boolean enabled;
}
