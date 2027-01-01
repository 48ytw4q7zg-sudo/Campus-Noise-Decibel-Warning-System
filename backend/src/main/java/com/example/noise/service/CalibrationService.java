package com.example.noise.service;

import com.example.noise.entity.CalibrationRecord;
import com.example.noise.entity.dto.CalibrationRecordRequest;

import java.util.List;

/** Sensor calibration audit and application service. */
public interface CalibrationService {
  List<CalibrationRecord> list(String deviceId, String location);
  CalibrationRecord create(CalibrationRecordRequest request, Long calibratedBy);
}
