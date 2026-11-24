package com.sky.dto;

import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FerryUserPageDTO {
    private int page = 1;
    private int pageSize = 20;
    private String username;
    private String realName;
    private FerryRole role;
}
