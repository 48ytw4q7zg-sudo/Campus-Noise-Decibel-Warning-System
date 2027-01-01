package com.example.noise.controller;

import com.example.noise.common.BusinessException;
import com.example.noise.mapper.NoiseRecordMapper;
import com.example.noise.service.NoiseRecordService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class NoiseControllerPaginationTest {

  @Test
  void standardQueryRejectsInvalidRawPageNumberBeforeMybatisPageConstruction() {
    NoiseRecordService service = mock(NoiseRecordService.class);
    NoiseRecordMapper mapper = mock(NoiseRecordMapper.class);
    NoiseController controller = new NoiseController(service, mapper);

    assertThatThrownBy(() -> controller.queryPage(
        0, 20, null, null, null, null, null, null, "time_point", "desc"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("pageNum");
    assertThatThrownBy(() -> controller.queryPage(
        -1, 20, null, null, null, null, null, null, "time_point", "desc"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("pageNum");

    verifyNoInteractions(service, mapper);
  }

  @Test
  void advancedQueryRejectsInvalidRawPageSizeBeforeMybatisPageConstruction() {
    NoiseRecordService service = mock(NoiseRecordService.class);
    NoiseRecordMapper mapper = mock(NoiseRecordMapper.class);
    NoiseController controller = new NoiseController(service, mapper);

    assertThatThrownBy(() -> controller.searchAdvanced(
        1, 0, null, null, null, null, null, null, null, null, "time_point", "desc"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("pageSize");
    assertThatThrownBy(() -> controller.searchAdvanced(
        1, 101, null, null, null, null, null, null, null, null, "time_point", "desc"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("pageSize");

    verifyNoInteractions(service, mapper);
  }

  @Test
  void sensorDeviceHeaderIsValidatedBeforeReplacingValidatedBodyField() {
    NoiseRecordService service = mock(NoiseRecordService.class);
    NoiseRecordMapper mapper = mock(NoiseRecordMapper.class);
    NoiseController controller = new NoiseController(service, mapper);
    org.springframework.mock.web.MockHttpServletRequest request =
        new org.springframework.mock.web.MockHttpServletRequest();
    request.addHeader("X-Device-Id", "invalid device id with spaces");
    com.example.noise.entity.dto.NoiseRecordRequest body =
        new com.example.noise.entity.dto.NoiseRecordRequest();
    body.setLocation("图书馆");
    body.setDecibel(60.0);
    body.setDeviceId("valid-body-device");

    assertThatThrownBy(() -> controller.createRecord(body, request))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("X-Device-Id");
    verifyNoInteractions(service, mapper);
  }

  @Test
  void oversizedSensorDeviceHeaderIsRejectedBeforeCallingService() {
    NoiseRecordService service = mock(NoiseRecordService.class);
    NoiseRecordMapper mapper = mock(NoiseRecordMapper.class);
    NoiseController controller = new NoiseController(service, mapper);
    org.springframework.mock.web.MockHttpServletRequest request =
        new org.springframework.mock.web.MockHttpServletRequest();
    request.addHeader("X-Device-Id", "d".repeat(51));
    com.example.noise.entity.dto.NoiseRecordRequest body =
        new com.example.noise.entity.dto.NoiseRecordRequest();
    body.setLocation("图书馆");
    body.setDecibel(60.0);

    assertThatThrownBy(() -> controller.createRecord(body, request))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("X-Device-Id");
    verifyNoInteractions(service, mapper);
  }

}
