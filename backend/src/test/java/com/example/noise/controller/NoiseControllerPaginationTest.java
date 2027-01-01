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
}
