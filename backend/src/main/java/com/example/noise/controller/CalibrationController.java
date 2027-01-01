package com.example.noise.controller;

import com.example.noise.common.BusinessException;
import com.example.noise.common.Result;
import com.example.noise.entity.CalibrationRecord;
import com.example.noise.entity.dto.CalibrationRecordRequest;
import com.example.noise.service.CalibrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** HTTP adapter for administrator-owned sensor calibration operations. */
@RestController
public class CalibrationController {
  private final CalibrationService calibrationService;

  public CalibrationController(CalibrationService calibrationService) {
    this.calibrationService = calibrationService;
  }

  @GetMapping("/api/noise/calibrations")
  public Result<List<CalibrationRecord>> list(
      @RequestParam(required = false) String deviceId,
      @RequestParam(required = false) String location,
      HttpServletRequest httpRequest) {
    requireAdministrator(httpRequest, "仅管理员可查看校准历史");
    return Result.success(calibrationService.list(deviceId, location));
  }

  @PostMapping("/api/noise/calibrations")
  public Result<Map<String, Object>> create(@Valid @RequestBody CalibrationRecordRequest request,
                                             HttpServletRequest httpRequest) {
    requireAdministrator(httpRequest, "仅管理员可登记传感器校准");
    Object rawUserId = httpRequest.getAttribute("userId");
    Long userId = rawUserId instanceof Long id ? id : null;
    CalibrationRecord record = calibrationService.create(request, userId);
    return Result.success(Map.of(
        "id", record.getId(),
        "deviceId", record.getDeviceId(),
        "location", record.getLocation(),
        "offsetDb", record.getOffsetDb(),
        "calibrationTime", record.getCalibrationTime()
    ), "校准记录已保存；后续该设备该功能区的新数据将使用此偏移量");
  }

  private void requireAdministrator(HttpServletRequest request, String message) {
    if (!"管理员".equals(request.getAttribute("role"))) {
      throw new BusinessException(403, message);
    }
  }
}
