package com.sky.ferry.mapper;

import com.sky.dto.FerryUserPageDTO;
import com.sky.entity.FerryUser;
import com.sky.vo.FerryUserVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface FerryAccountMapper {
    void insertUser(FerryUser user);

    FerryUser lockByUsername(@Param("username") String username);

    FerryUser lockById(@Param("id") long id);

    FerryUserVO findProfile(@Param("id") long id);

    List<FerryUserVO> pageUsers(@Param("query") FerryUserPageDTO query, @Param("offset") long offset);

    long countEligiblePassenger(@Param("id") long id);

    long countUsers(@Param("query") FerryUserPageDTO query);

    void updateProfile(FerryUser user);

    void updatePassword(@Param("id") long id, @Param("passwordHash") String passwordHash);

    void updateLoginFailures(@Param("id") long id, @Param("count") int count,
                             @Param("lockedUntil") LocalDateTime lockedUntil);

    List<Long> lockEnabledAdmins();

    boolean hasEnabledAdmin();

    void setEnabled(@Param("id") long id, @Param("enabled") boolean enabled);

    void deleteUser(@Param("id") long id);

    void insertSession(@Param("tokenHash") String tokenHash, @Param("userId") long userId,
                       @Param("expiresAt") LocalDateTime expiresAt);

    FerryUserVO findSessionUser(@Param("tokenHash") String tokenHash);

    void deleteSession(@Param("tokenHash") String tokenHash);

    void deleteUserSessions(@Param("id") long id);

    void deleteExpiredSessions(@Param("id") long id);
}
