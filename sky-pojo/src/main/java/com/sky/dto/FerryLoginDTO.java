package com.sky.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FerryLoginDTO {
    private String username;
    private String password;
    private boolean rememberMe;
}
