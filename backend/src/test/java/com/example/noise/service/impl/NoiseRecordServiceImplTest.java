package com.example.noise.service.impl;

import com.example.noise.common.BusinessException;
import com.example.noise.entity.NoiseRecord;
import com.example.noise.entity.dto.NoiseRecordRequest;
import com.example.noise.entity.dto.NoiseLatestVO;
import com.example.noise.mapper.NoiseRecordMapper;
import com.example.noise.service.ThresholdService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("NoiseRecordServiceImpl tests")
class NoiseRecordServiceImplTest {

  @Mock
  private NoiseRecordMapper noiseRecordMapper;

  @Mock
  private ThresholdService thresholdService;

  @InjectMocks
  private NoiseRecordServiceImpl noiseRecordService;

  @Test
  @DisplayName("dashboard areas use a stable, documented display order")
  void shouldReturnLatestAreasInStableOrder() {
    NoiseRecord dormitory = record(4L, "宿舍");
    NoiseRecord playground = record(3L, "操场");
    NoiseRecord library = record(1L, "图书馆");
    NoiseRecord cafeteria = record(2L, "食堂");

    // Deliberately provide records in a different order from the dashboard contract.
    when(noiseRecordMapper.selectLatestPerArea())
        .thenReturn(List.of(dormitory, playground, cafeteria, library));
    when(noiseRecordMapper.selectThresholdRulesBatch()).thenReturn(List.of());
    when(noiseRecordMapper.selectAreaConfigsBatch()).thenReturn(List.of());

    List<NoiseLatestVO> result = noiseRecordService.getLatestPerArea();

    assertThat(result)
        .extracting(NoiseLatestVO::getLocation)
        .containsExactly("图书馆", "食堂", "操场", "宿舍");
  }

  @Test
  @DisplayName("rejects NaN and infinite decibel values")
  void shouldRejectNonFiniteDecibelValues() {
    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(Double.NaN);
    assertThrows(BusinessException.class, () -> noiseRecordService.createRecord(request, true));
    request.setDecibel(Double.POSITIVE_INFINITY);
    assertThrows(BusinessException.class, () -> noiseRecordService.createRecord(request, true));
    request.setDecibel(Double.NEGATIVE_INFINITY);
    assertThrows(BusinessException.class, () -> noiseRecordService.createRecord(request, true));
    verifyNoInteractions(noiseRecordMapper);
  }

  private NoiseRecord record(Long id, String location) {
    NoiseRecord record = new NoiseRecord();
    record.setId(id);
    record.setLocation(location);
    record.setDecibel(new java.math.BigDecimal("60.0"));
    record.setTimePoint(LocalDateTime.of(2026, 12, 29, 10, 0));
    record.setIsAbnormal(0);
    return record;
  }
}
