package com.sky.dto;

import com.sky.enumeration.FerryRole;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FerryStaffCreateDTO extends FerryRegistrationDTO {
    private FerryRole role;
}
