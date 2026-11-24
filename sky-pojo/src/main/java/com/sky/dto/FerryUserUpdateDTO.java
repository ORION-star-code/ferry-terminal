package com.sky.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FerryUserUpdateDTO extends FerryProfileUpdateDTO {
    private String identityNo;
}
