package com.sky.ferry.service;

import com.sky.dto.FerryLoginDTO;
import com.sky.dto.FerryPasswordDTO;
import com.sky.dto.FerryProfileUpdateDTO;
import com.sky.dto.FerryRegistrationDTO;
import com.sky.dto.FerryStaffCreateDTO;
import com.sky.dto.FerryUserPageDTO;
import com.sky.dto.FerryUserUpdateDTO;
import com.sky.result.PageResult;
import com.sky.vo.FerryLoginVO;
import com.sky.vo.FerryUserVO;

public interface FerryAccountService {
    long register(FerryRegistrationDTO input);

    long createStaff(FerryStaffCreateDTO input);

    FerryLoginVO login(FerryLoginDTO input);

    void bootstrapAdmin(FerryRegistrationDTO input);

    FerryUserVO profile(long id);

    PageResult<FerryUserVO> page(FerryUserPageDTO query);

    void updateSelf(long id, FerryProfileUpdateDTO input);

    void updateUser(long id, FerryUserUpdateDTO input);

    void changePassword(long id, FerryPasswordDTO input);

    void resetPassword(long id, String newPassword);

    void setEnabled(long id, boolean enabled);

    void deleteUser(long id);

    void logout(String tokenHash);

    FerryUserVO findSessionUser(String tokenHash);
}
