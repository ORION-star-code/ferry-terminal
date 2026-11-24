package com.sky.vo;

import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.Instant;

@Getter
@RequiredArgsConstructor
public class FerryLoginVO {
    private final Long id;
    private final String username;
    private final String realName;
    private final FerryRole role;
    private final String redirectPath;
    private final String token;
    private final Instant expiresAt;
}
