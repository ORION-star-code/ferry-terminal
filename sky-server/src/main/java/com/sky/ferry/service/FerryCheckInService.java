package com.sky.ferry.service;

import com.sky.dto.FerryOperations.CheckIn;
import com.sky.enumeration.FerryRole;
import com.sky.result.PageResult;
import java.util.List;
import java.util.Map;

public interface FerryCheckInService {
    List<Map<String, Object>> preview(long sailing, String number);

    Map<String, Object> confirm(CheckIn input, long inspector);

    PageResult<Map<String, Object>> records(long sailing, int page, int size);

    Map<String, Object> counts(long sailing);

    PageResult<Map<String, Object>> personal(long user, String status, int page, int size);

    Map<String, Object> personalTicket(long user, String number);

    String printTicket(long user, FerryRole role, String ticketNo);
}
