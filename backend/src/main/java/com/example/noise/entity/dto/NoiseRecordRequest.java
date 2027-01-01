package com.example.noise.entity.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 噪声记录请求 DTO — P0-2 噪声数据采集入参
 */
@Data
public class NoiseRecordRequest {

  /** 功能区名称 */
  @NotBlank(message = "功能区不能为空")
  private String location;

  /** 分贝值，范围 20.0 ~ 120.0 */
  @NotNull(message = "分贝值不能为空")
  @DecimalMin(value = "20.0", message = "分贝值不能小于 20.0")
  @DecimalMax(value = "120.0", message = "分贝值不能大于 120.0")
  private Double decibel;

  /** 采集时间点（可空，为空取服务器当前时间） */
  private LocalDateTime timePoint;

  /** 采集设备 ID（可空） */
  @Size(max = 50, message = "deviceId 最长 50 个字符")
  @Pattern(regexp = "^(?:|[A-Za-z0-9._:-]{1,50})$", message = "deviceId 只能包含字母、数字及 . _ : -")
  private String deviceId;

  /** 传感器本地生成的稳定事件 ID；离线补传与重试必须复用同一个 ID */
  @Pattern(regexp = "^[A-Za-z0-9._:-]{1,80}$", message = "eventId 只能包含字母、数字及 . _ : -，长度 1-80")
  private String eventId;
}
