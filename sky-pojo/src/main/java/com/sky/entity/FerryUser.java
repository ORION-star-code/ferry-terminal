package com.sky.entity;

import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class FerryUser {
    private Long id;
    private String username;
    private String passwordHash;
    private String realName;
    private String mobile;
    private String identityNo;
    private FerryRole role;
    private boolean enabled;
    private int failedAttempts;
    private LocalDateTime lockedUntil;
}
