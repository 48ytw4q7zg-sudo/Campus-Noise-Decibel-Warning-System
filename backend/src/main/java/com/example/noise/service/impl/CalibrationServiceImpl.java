package com.example.noise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.noise.common.BusinessException;
import com.example.noise.entity.CalibrationRecord;
import com.example.noise.entity.dto.CalibrationRecordRequest;
import com.example.noise.mapper.CalibrationRecordMapper;
import com.example.noise.service.CalibrationService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/** Owns calibration validation, offset calculation, and persistence. */
@Service
public class CalibrationServiceImpl implements CalibrationService {
  private static final Set<String> LOCATIONS = Set.of("图书馆", "食堂", "操场", "宿舍");
  private final CalibrationRecordMapper mapper;

  public CalibrationServiceImpl(CalibrationRecordMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public List<CalibrationRecord> list(String deviceId, String location) {
    LambdaQueryWrapper<CalibrationRecord> query = new LambdaQueryWrapper<CalibrationRecord>()
        .orderByDesc(CalibrationRecord::getCalibrationTime)
        .orderByDesc(CalibrationRecord::getId)
        .last("LIMIT 100");
    if (deviceId != null && !deviceId.isBlank()) {
      String normalizedDeviceId = deviceId.trim();
      if (!normalizedDeviceId.matches("[A-Za-z0-9._:-]{1,50}")) {
        throw new BusinessException(400, "设备 ID 不合法");
      }
      query.eq(CalibrationRecord::getDeviceId, normalizedDeviceId);
    }
    if (location != null && !location.isBlank()) {
      if (!LOCATIONS.contains(location)) {
        throw new BusinessException(400, "功能区不合法");
      }
      query.eq(CalibrationRecord::getLocation, location);
    }
    return mapper.selectList(query);
  }

  @Override
  public CalibrationRecord create(CalibrationRecordRequest request, Long calibratedBy) {
    if (request == null || request.getDeviceId() == null || request.getDeviceId().isBlank()) {
      throw new BusinessException(400, "设备 ID 不能为空");
    }
    String deviceId = request.getDeviceId().trim();
    if (!deviceId.matches("[A-Za-z0-9._:-]{1,50}") || !LOCATIONS.contains(request.getLocation())) {
      throw new BusinessException(400, "设备 ID 或功能区不合法");
    }
    Double referenceValue = request.getReferenceDb();
    Double measuredValue = request.getMeasuredDb();
    if (referenceValue == null || measuredValue == null
        || !Double.isFinite(referenceValue) || !Double.isFinite(measuredValue)
        || referenceValue < 20.0 || referenceValue > 120.0
        || measuredValue < 20.0 || measuredValue > 120.0) {
      throw new BusinessException(400, "参考声级与设备读数必须是 20.0-120.0 之间的有限数值");
    }

    BigDecimal reference = BigDecimal.valueOf(referenceValue).setScale(1, RoundingMode.HALF_UP);
    BigDecimal measured = BigDecimal.valueOf(measuredValue).setScale(1, RoundingMode.HALF_UP);
    BigDecimal offset = reference.subtract(measured).setScale(2, RoundingMode.UNNECESSARY);
    if (offset.abs().compareTo(BigDecimal.TEN) > 0) {
      throw new BusinessException(400, "校准偏移超过 ±10.00 dB(A)，请检查参考声级计与设备");
    }

    CalibrationRecord record = new CalibrationRecord();
    record.setDeviceId(deviceId);
    record.setLocation(request.getLocation());
    record.setReferenceDb(reference);
    record.setMeasuredDb(measured);
    record.setOffsetDb(offset);
    record.setCalibratedBy(calibratedBy);
    record.setCalibrationTime(LocalDateTime.now().withNano(0));
    record.setNote(request.getNote());
    if (mapper.insert(record) != 1) {
      throw new BusinessException(500, "校准记录写入失败");
    }
    return record;
  }
}
