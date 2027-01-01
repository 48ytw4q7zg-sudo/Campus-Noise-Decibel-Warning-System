package com.example.noise.service.impl;

import com.example.noise.common.BusinessException;
import com.example.noise.entity.CalibrationRecord;
import com.example.noise.entity.dto.CalibrationRecordRequest;
import com.example.noise.mapper.CalibrationRecordMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalibrationServiceImplTest {
  @Mock private CalibrationRecordMapper mapper;
  @InjectMocks private CalibrationServiceImpl calibrationService;

  private CalibrationRecordRequest request(double reference, double measured) {
    CalibrationRecordRequest request = new CalibrationRecordRequest();
    request.setDeviceId("sensor-01");
    request.setLocation("图书馆");
    request.setReferenceDb(reference);
    request.setMeasuredDb(measured);
    request.setNote("annual calibration");
    return request;
  }

  @Test
  void createCalculatesOffsetAndPersistsTheAuditIdentityInServiceLayer() {
    when(mapper.insert(any(CalibrationRecord.class))).thenAnswer(invocation -> {
      ((CalibrationRecord) invocation.getArgument(0)).setId(42L);
      return 1;
    });

    CalibrationRecord result = calibrationService.create(request(68.0, 66.5), 7L);

    ArgumentCaptor<CalibrationRecord> captured = ArgumentCaptor.forClass(CalibrationRecord.class);
    verify(mapper).insert(captured.capture());
    assertThat(result.getId()).isEqualTo(42L);
    assertThat(captured.getValue().getDeviceId()).isEqualTo("sensor-01");
    assertThat(captured.getValue().getReferenceDb()).isEqualByComparingTo("68.0");
    assertThat(captured.getValue().getMeasuredDb()).isEqualByComparingTo("66.5");
    assertThat(captured.getValue().getOffsetDb()).isEqualByComparingTo("1.50");
    assertThat(captured.getValue().getCalibratedBy()).isEqualTo(7L);
    assertThat(captured.getValue().getCalibrationTime().getNano()).isZero();
  }

  @Test
  void createRejectsNonFiniteMeasurementsBeforeMapperWrite() {
    assertThatThrownBy(() -> calibrationService.create(request(Double.NaN, 60.0), 7L))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("有限数值");
    assertThatThrownBy(() -> calibrationService.create(request(60.0, Double.POSITIVE_INFINITY), 7L))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("有限数值");
    verifyNoInteractions(mapper);
  }

  @Test
  void createRejectsOffsetsOutsideTenDecibels() {
    assertThatThrownBy(() -> calibrationService.create(request(90.0, 79.9), 7L))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("±10.00");
    verify(mapper, never()).insert(any(CalibrationRecord.class));
  }

  @Test
  void createRejectsUnknownAreaAndMalformedDeviceId() {
    CalibrationRecordRequest invalidArea = request(66.0, 65.0);
    invalidArea.setLocation("未知区域");
    CalibrationRecordRequest invalidDevice = request(66.0, 65.0);
    invalidDevice.setDeviceId("sensor id with spaces");

    assertThatThrownBy(() -> calibrationService.create(invalidArea, 7L))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> calibrationService.create(invalidDevice, 7L))
        .isInstanceOf(BusinessException.class);
    verifyNoInteractions(mapper);
  }
}
