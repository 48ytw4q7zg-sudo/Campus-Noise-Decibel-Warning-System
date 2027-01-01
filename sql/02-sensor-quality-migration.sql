-- Sensor data quality migration (MySQL 8+)
-- Run once against the existing campus_noise database before deploying this PR.
-- Do not run against an empty DB after sql/01-init.sql has already created the new columns.
ALTER TABLE noise_record
  ADD COLUMN source_event_id VARCHAR(80) NULL COMMENT '设备端稳定事件ID，用于离线补传幂等',
  ADD COLUMN raw_decibel DECIMAL(5,1) NULL COMMENT '传感器校准前原始读数',
  ADD COLUMN calibration_id BIGINT NULL COMMENT '应用的校准记录ID',
  ADD COLUMN calibration_offset_db DECIMAL(4,2) NOT NULL DEFAULT 0.00 COMMENT '应用校准偏移dB(A)',
  ADD UNIQUE KEY uq_nr_device_event (device_id, source_event_id),
  ADD KEY idx_nr_calibration_id (calibration_id);

ALTER TABLE area_config
  ADD COLUMN hysteresis_db DECIMAL(3,1) NOT NULL DEFAULT 2.0 COMMENT '异常解除滞回宽度dB(A)';

CREATE TABLE sensor_calibration (
  id BIGINT NOT NULL AUTO_INCREMENT,
  device_id VARCHAR(50) NOT NULL,
  location VARCHAR(10) NOT NULL,
  reference_db DECIMAL(5,1) NOT NULL,
  measured_db DECIMAL(5,1) NOT NULL,
  offset_db DECIMAL(4,2) NOT NULL,
  calibrated_by BIGINT NULL,
  calibration_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  note VARCHAR(200) NULL,
  PRIMARY KEY (id),
  INDEX idx_calibration_device_location_time (device_id, location, calibration_time),
  CONSTRAINT fk_calibration_user FOREIGN KEY (calibrated_by) REFERENCES user(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='传感器声级校准历史';
