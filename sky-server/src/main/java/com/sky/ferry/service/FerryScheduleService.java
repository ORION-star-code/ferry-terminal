package com.sky.ferry.service;

import com.sky.dto.FerryOperations.BatchSailing;
import com.sky.dto.FerryOperations.Route;
import com.sky.dto.FerryOperations.Sailing;
import com.sky.dto.FerryOperations.Vessel;
import com.sky.result.PageResult;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface FerryScheduleService {
    PageResult<Map<String, Object>> routes(String name, String origin, String destination, int page, int size);

    Map<String, Object> routeDetail(long id, boolean publicOnly);

    long saveRoute(Long id, Route input);

    void deleteRoute(long id);

    PageResult<Map<String, Object>> vessels(String name, int page, int size);

    Map<String, Object> vesselDetail(long id);

    long saveVessel(Long id, Vessel input);

    void deleteVessel(long id);

    PageResult<Map<String, Object>> sailings(Long routeId, Long vesselId, String origin, String destination,
                               LocalDate date, boolean publicOnly, boolean archived, int page, int size);

    Map<String, Object> sailingDetail(long id, boolean publicOnly);

    long saveSailing(Long id, Sailing input);

    List<Long> createBatch(BatchSailing input);

    void publish(long id);

    void archiveSailing(long id);

    List<Long> findDueSailingIds();
}
