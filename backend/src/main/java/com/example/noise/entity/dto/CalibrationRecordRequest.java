package com.example.noise.entity.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 使用可溯源参考声级计对单个设备/功能区做一次校准。 */
@Data
public class CalibrationRecordRequest {
  @NotBlank
  @Size(max = 50)
  private String deviceId;

  @NotBlank
  private String location;

  @DecimalMin("20.0")
  @DecimalMax("120.0")
  private Double referenceDb;

  @DecimalMin("20.0")
  @DecimalMax("120.0")
  private Double measuredDb;

  @Size(max = 200)
  private String note;
}
