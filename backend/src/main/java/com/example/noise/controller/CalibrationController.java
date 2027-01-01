package com.example.noise.controller;

import com.example.noise.common.BusinessException;
import com.example.noise.common.Result;
import com.example.noise.entity.CalibrationRecord;
import com.example.noise.entity.dto.CalibrationRecordRequest;
import com.example.noise.mapper.CalibrationRecordMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 仅管理员可写入校准历史，设备上报自动引用最近一次有效记录。 */
@RestController
public class CalibrationController {
  private static final Set<String> LOCATIONS = Set.of("图书馆", "食堂", "操场", "宿舍");
  private final CalibrationRecordMapper calibrationRecordMapper;

  public CalibrationController(CalibrationRecordMapper calibrationRecordMapper) {
    this.calibrationRecordMapper = calibrationRecordMapper;
  }


  @GetMapping("/api/noise/calibrations")
  public Result<List<CalibrationRecord>> list(
      @RequestParam(required = false) String deviceId,
      @RequestParam(required = false) String location,
      HttpServletRequest httpRequest) {
    if (!"管理员".equals(httpRequest.getAttribute("role"))) {
      throw new BusinessException(403, "仅管理员可查看校准历史");
    }
    LambdaQueryWrapper<CalibrationRecord> query = new LambdaQueryWrapper<CalibrationRecord>()
        .orderByDesc(CalibrationRecord::getCalibrationTime)
        .last("LIMIT 100");
    if (deviceId != null && !deviceId.isBlank()) query.eq(CalibrationRecord::getDeviceId, deviceId.trim());
    if (location != null && !location.isBlank()) {
      if (!LOCATIONS.contains(location)) throw new BusinessException(400, "功能区不合法");
      query.eq(CalibrationRecord::getLocation, location);
    }
    return Result.success(calibrationRecordMapper.selectList(query));
  }

  @PostMapping("/api/noise/calibrations")
  public Result<Map<String, Object>> create(@Valid @RequestBody CalibrationRecordRequest request,
                                             HttpServletRequest httpRequest) {
    if (!"管理员".equals(httpRequest.getAttribute("role"))) {
      throw new BusinessException(403, "仅管理员可登记传感器校准");
    }
    String deviceId = request.getDeviceId().trim();
    if (!deviceId.matches("[A-Za-z0-9._:-]{1,50}") || !LOCATIONS.contains(request.getLocation())) {
      throw new BusinessException(400, "设备 ID 或功能区不合法");
    }
    if (request.getReferenceDb() == null || request.getMeasuredDb() == null) {
      throw new BusinessException(400, "参考声级与设备读数不能为空");
    }
    BigDecimal reference = BigDecimal.valueOf(request.getReferenceDb()).setScale(1, java.math.RoundingMode.HALF_UP);
    BigDecimal measured = BigDecimal.valueOf(request.getMeasuredDb()).setScale(1, java.math.RoundingMode.HALF_UP);
    BigDecimal offset = reference.subtract(measured).setScale(2, java.math.RoundingMode.UNNECESSARY);
    if (offset.abs().compareTo(BigDecimal.TEN) > 0) {
      throw new BusinessException(400, "校准偏移超过 ±10.00 dB(A)，请检查参考声级计与设备");
    }

    CalibrationRecord record = new CalibrationRecord();
    record.setDeviceId(deviceId);
    record.setLocation(request.getLocation());
    record.setReferenceDb(reference);
    record.setMeasuredDb(measured);
    record.setOffsetDb(offset);
    Object userId = httpRequest.getAttribute("userId");
    record.setCalibratedBy(userId instanceof Long id ? id : null);
    record.setCalibrationTime(LocalDateTime.now());
    record.setNote(request.getNote());
    calibrationRecordMapper.insert(record);
    return Result.success(Map.of(
        "id", record.getId(),
        "deviceId", record.getDeviceId(),
        "location", record.getLocation(),
        "offsetDb", record.getOffsetDb(),
        "calibrationTime", record.getCalibrationTime()
    ), "校准记录已保存；后续该设备该功能区的新数据将使用此偏移量");
  }
}
