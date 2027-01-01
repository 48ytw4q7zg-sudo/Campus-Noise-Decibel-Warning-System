package com.example.noise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 传感器声级校准审计记录；新上报只应用该设备/功能区最近一次校准。 */
@Data
@TableName("sensor_calibration")
public class CalibrationRecord {
  @TableId(type = IdType.AUTO)
  private Long id;
  @TableField("device_id")
  private String deviceId;
  @TableField("location")
  private String location;
  @TableField("reference_db")
  private BigDecimal referenceDb;
  @TableField("measured_db")
  private BigDecimal measuredDb;
  @TableField("offset_db")
  private BigDecimal offsetDb;
  @TableField("calibrated_by")
  private Long calibratedBy;
  @TableField("calibration_time")
  private LocalDateTime calibrationTime;
  @TableField("note")
  private String note;
}
