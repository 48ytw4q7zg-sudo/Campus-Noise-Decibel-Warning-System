package com.example.noise.service.impl;

import com.example.noise.entity.CalibrationRecord;
import com.example.noise.entity.NoiseRecord;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import com.example.noise.entity.dto.NoiseLatestVO;
import com.example.noise.mapper.CalibrationRecordMapper;
import com.example.noise.mapper.NoiseRecordMapper;
import com.example.noise.entity.dto.NoiseRecordRequest;
import com.example.noise.service.ThresholdService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("NoiseRecordServiceImpl tests")
class NoiseRecordServiceImplTest {

  @BeforeAll
  static void initializeMybatisPlusLambdaMetadata() {
    TableInfoHelper.initTableInfo(
        new MapperBuilderAssistant(new Configuration(), "noise-test"),
        NoiseRecord.class);
    TableInfoHelper.initTableInfo(
        new MapperBuilderAssistant(new Configuration(), "calibration-test"),
        CalibrationRecord.class);
  }

  @Mock
  private NoiseRecordMapper noiseRecordMapper;

  @Mock
  private CalibrationRecordMapper calibrationRecordMapper;

  @Mock
  private ThresholdService thresholdService;

  @InjectMocks
  private NoiseRecordServiceImpl noiseRecordService;

  @Test
  @DisplayName("both noise query APIs reject invalid page numbers and page sizes before mapper access")
  void rejectsInvalidPaginationForStandardAndAdvancedQueries() {
    List<com.baomidou.mybatisplus.core.metadata.IPage<NoiseRecord>> invalidPages = List.of(
        new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 0),
        new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 101)
    );

    for (var page : invalidPages) {
      assertThatThrownBy(() -> noiseRecordService.queryPage(
          page, null, null, null, null, null, null, "time_point", "desc"))
          .isInstanceOf(com.example.noise.common.BusinessException.class)
          .hasMessageContaining("pageSize");
      assertThatThrownBy(() -> noiseRecordService.searchAdvanced(
          page, null, null, null, null, null, null, null, null, "time_point", "desc"))
          .isInstanceOf(com.example.noise.common.BusinessException.class)
          .hasMessageContaining("pageSize");
    }

    org.mockito.Mockito.verifyNoInteractions(noiseRecordMapper);
  }

  @Test
  @DisplayName("standard and advanced queries default null sort keys without a Map null lookup")
  void nullSortKeyUsesTimePointDefault() {
    noiseRecordService.queryPage(
        new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 20),
        null, null, null, null, null, null, null, "desc");
    noiseRecordService.searchAdvanced(
        new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 20),
        null, null, null, null, null, null, null, null, null, "desc");

    org.mockito.Mockito.verify(noiseRecordMapper, org.mockito.Mockito.times(2))
        .selectPage(any(), any());
  }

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
  @DisplayName("calibration offset is applied while raw reading and applied calibration remain auditable")
  void sensorReadingUsesLatestCalibration() {
    CalibrationRecord calibration = new CalibrationRecord();
    calibration.setId(41L);
    calibration.setDeviceId("sensor-01");
    calibration.setLocation("图书馆");
    calibration.setOffsetDb(new java.math.BigDecimal("1.50"));
    calibration.setCalibrationTime(LocalDateTime.of(2026, 12, 20, 10, 0));
    when(noiseRecordMapper.selectOne(any())).thenReturn(null);
    when(calibrationRecordMapper.selectOne(any())).thenReturn(calibration);
    when(noiseRecordMapper.insert(any(NoiseRecord.class))).thenAnswer(invocation -> {
      ((NoiseRecord) invocation.getArgument(0)).setId(99L);
      return 1;
    });

    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(66.0);
    request.setDeviceId("sensor-01");
    request.setEventId("evt-2027-0001");
    request.setTimePoint(LocalDateTime.of(2026, 12, 29, 10, 0));
    Long id = noiseRecordService.createRecord(request, true);

    assertThat(id).isEqualTo(99L);
    org.mockito.ArgumentCaptor<NoiseRecord> saved =
        org.mockito.ArgumentCaptor.forClass(NoiseRecord.class);
    org.mockito.Mockito.verify(noiseRecordMapper).insert(saved.capture());
    assertThat(saved.getValue().getRawDecibel()).isEqualByComparingTo("66.0");
    assertThat(saved.getValue().getDecibel()).isEqualByComparingTo("67.5");
    assertThat(saved.getValue().getCalibrationId()).isEqualTo(41L);
    assertThat(saved.getValue().getCalibrationOffsetDb()).isEqualByComparingTo("1.50");
    assertThat(saved.getValue().getSourceEventId()).isEqualTo("evt-2027-0001");
  }

  @Test
  @DisplayName("replayed offline event returns original record without reinserting")
  void sensorOfflineRetryIsIdempotent() {
    NoiseRecord existing = record(123L, "图书馆");
    existing.setDeviceId("sensor-01");
    existing.setSourceEventId("evt-stable-7");
    when(noiseRecordMapper.selectOne(any())).thenReturn(existing);

    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(60.0);
    request.setDeviceId("sensor-01");
    request.setEventId("evt-stable-7");
    request.setTimePoint(existing.getTimePoint());

    assertThat(noiseRecordService.createRecord(request, true)).isEqualTo(123L);
    org.mockito.Mockito.verify(noiseRecordMapper, org.mockito.Mockito.never()).insert(any(NoiseRecord.class));
    org.mockito.Mockito.verifyNoInteractions(calibrationRecordMapper);
  }

  @Test
  @DisplayName("a concurrent unique-key insert race returns the matching original record")
  void sensorOfflineRetryRemainsIdempotentWhenUniqueConstraintWinsRace() {
    NoiseRecord existing = record(124L, "图书馆");
    existing.setDeviceId("sensor-01");
    existing.setSourceEventId("evt-race-1");
    existing.setRawDecibel(new java.math.BigDecimal("55.0"));
    when(noiseRecordMapper.selectOne(any())).thenReturn(null, existing);
    org.mockito.Mockito.doThrow(new org.springframework.dao.DuplicateKeyException("duplicate event key"))
        .when(noiseRecordMapper).insert(any(NoiseRecord.class));

    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(55.0);
    request.setDeviceId("sensor-01");
    request.setEventId("evt-race-1");
    request.setTimePoint(existing.getTimePoint());

    assertThat(noiseRecordService.createRecord(request, true)).isEqualTo(124L);
    org.mockito.Mockito.verify(noiseRecordMapper, org.mockito.Mockito.times(2)).selectOne(any());
    org.mockito.Mockito.verify(noiseRecordMapper).insert(any(NoiseRecord.class));
  }

  @Test
  @DisplayName("reusing a device event id for different sample data is rejected")
  void rejectsConflictingOfflineEventReplay() {
    NoiseRecord existing = record(123L, "图书馆");
    existing.setDeviceId("sensor-01");
    existing.setSourceEventId("evt-stable-7");
    when(noiseRecordMapper.selectOne(any())).thenReturn(existing);

    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(55.0);
    request.setDeviceId("sensor-01");
    request.setEventId("evt-stable-7");
    request.setTimePoint(existing.getTimePoint());

    assertThatThrownBy(() -> noiseRecordService.createRecord(request, true))
        .isInstanceOf(com.example.noise.common.BusinessException.class)
        .hasMessageContaining("采样内容不一致");
    org.mockito.Mockito.verify(noiseRecordMapper, org.mockito.Mockito.never()).insert(any(NoiseRecord.class));
    org.mockito.Mockito.verifyNoInteractions(calibrationRecordMapper);
  }

  @Test
  @DisplayName("service rejects invalid device ids even when they arrive through an overriding header")
  void rejectsInvalidSensorDeviceIdAtServiceBoundary() {
    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(55.0);
    request.setDeviceId("x".repeat(51));

    assertThatThrownBy(() -> noiseRecordService.createRecord(request, true))
        .isInstanceOf(com.example.noise.common.BusinessException.class)
        .hasMessageContaining("deviceId 格式不合法");
    org.mockito.Mockito.verifyNoInteractions(noiseRecordMapper, calibrationRecordMapper);
  }

  @Test
  @DisplayName("service rejects event ids beyond the database column contract")
  void rejectsOversizedSensorEventIdAtServiceBoundary() {
    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(55.0);
    request.setDeviceId("sensor-01");
    request.setEventId("e".repeat(81));

    assertThatThrownBy(() -> noiseRecordService.createRecord(request, true))
        .isInstanceOf(com.example.noise.common.BusinessException.class)
        .hasMessageContaining("eventId 格式不合法");
    org.mockito.Mockito.verifyNoInteractions(noiseRecordMapper, calibrationRecordMapper);
  }

  @Test
  @DisplayName("rejects NaN and infinite sensor readings before BigDecimal conversion")
  void rejectsNonFiniteSensorReadings() {
    for (double invalid : new double[] {
        Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY
    }) {
      NoiseRecordRequest request = new NoiseRecordRequest();
      request.setLocation("图书馆");
      request.setDecibel(invalid);
      request.setDeviceId("sensor-01");

      assertThatThrownBy(() -> noiseRecordService.createRecord(request, true))
          .isInstanceOf(com.example.noise.common.BusinessException.class)
          .hasMessageContaining("分贝值不在合法范围内");
    }

    org.mockito.Mockito.verifyNoInteractions(noiseRecordMapper, calibrationRecordMapper);
  }


  @Test
  @DisplayName("batch import rejects null and over-limit lists before attempting row writes")
  void batchImportEnforcesCollectionBounds() {
    com.example.noise.entity.dto.NoiseRecordBatchDTO missing =
        new com.example.noise.entity.dto.NoiseRecordBatchDTO();
    assertThatThrownBy(() -> noiseRecordService.batchCreate(missing))
        .isInstanceOf(com.example.noise.common.BusinessException.class)
        .hasMessageContaining("批量数据超限");

    com.example.noise.entity.dto.NoiseRecordBatchDTO tooLarge =
        new com.example.noise.entity.dto.NoiseRecordBatchDTO();
    tooLarge.setRecords(java.util.Collections.nCopies(5001, new NoiseRecordRequest()));
    assertThatThrownBy(() -> noiseRecordService.batchCreate(tooLarge))
        .isInstanceOf(com.example.noise.common.BusinessException.class)
        .hasMessageContaining("批量数据超限");
    org.mockito.Mockito.verifyNoInteractions(noiseRecordMapper, calibrationRecordMapper);
  }

  @Test
  @DisplayName("batch import accepts exactly 5000 rows and preserves per-row success/failure counts")
  void batchImportAcceptsMaximumBatchAndReportsPartialFailures() {
    NoiseRecordRequest valid = new NoiseRecordRequest();
    valid.setLocation("图书馆");
    valid.setDecibel(60.0);
    NoiseRecordRequest invalid = new NoiseRecordRequest();
    invalid.setLocation("未知区域");
    invalid.setDecibel(60.0);
    com.example.noise.entity.dto.NoiseRecordBatchDTO mixed =
        new com.example.noise.entity.dto.NoiseRecordBatchDTO();
    mixed.setRecords(List.of(valid, invalid));
    when(noiseRecordMapper.insert(any(NoiseRecord.class))).thenAnswer(invocation -> {
      ((NoiseRecord) invocation.getArgument(0)).setId(501L);
      return 1;
    });

    java.util.Map<String, Integer> mixedResult = noiseRecordService.batchCreate(mixed);
    assertThat(mixedResult).containsEntry("successCount", 1).containsEntry("failCount", 1);

    NoiseRecordRequest bad = new NoiseRecordRequest();
    bad.setLocation("图书馆");
    com.example.noise.entity.dto.NoiseRecordBatchDTO atLimit =
        new com.example.noise.entity.dto.NoiseRecordBatchDTO();
    atLimit.setRecords(java.util.Collections.nCopies(5000, bad));
    java.util.Map<String, Integer> boundaryResult = noiseRecordService.batchCreate(atLimit);
    assertThat(boundaryResult).containsEntry("successCount", 0).containsEntry("failCount", 5000);
  }

  @Test
  @DisplayName("date range filters include the exact start-of-day and end-of-day boundaries")
  void queryRangeUsesInclusiveDayBoundaries() {
    java.util.concurrent.atomic.AtomicReference<
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<NoiseRecord>> captured =
        new java.util.concurrent.atomic.AtomicReference<>();
    when(noiseRecordMapper.selectPage(any(), any())).thenAnswer(invocation -> {
      captured.set((com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<NoiseRecord>)
          invocation.getArgument(1));
      return invocation.getArgument(0);
    });

    noiseRecordService.queryPage(
        new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 20),
        null, "2026-12-01", "2026-12-31", null, null, null, "time_point", "asc");

    String sqlSegment = captured.get().getSqlSegment().toLowerCase();
    assertThat(sqlSegment).contains("time_point >=", "time_point <=");
    assertThat(captured.get().getParamNameValuePairs().values()).contains(
        LocalDateTime.of(2026, 12, 1, 0, 0),
        LocalDateTime.of(2026, 12, 31, 23, 59, 59));
  }

  @Test
  @DisplayName("offline sample exactly at a calibration timestamp uses that calibration record")
  void historicalCalibrationIsInclusiveAtSampleTimestamp() {
    LocalDateTime sampleTime = LocalDateTime.of(2026, 12, 15, 10, 30, 0);
    CalibrationRecord calibrationAtBoundary = new CalibrationRecord();
    calibrationAtBoundary.setId(77L);
    calibrationAtBoundary.setDeviceId("sensor-history");
    calibrationAtBoundary.setLocation("图书馆");
    calibrationAtBoundary.setCalibrationTime(sampleTime);
    calibrationAtBoundary.setOffsetDb(new java.math.BigDecimal("2.25"));
    when(noiseRecordMapper.selectOne(any())).thenReturn(null);
    when(calibrationRecordMapper.selectOne(any())).thenAnswer(invocation -> {
      com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<CalibrationRecord> query =
          invocation.getArgument(0);
      String sqlSegment = query.getSqlSegment().toLowerCase();
      assertThat(sqlSegment).contains(
          "calibration_time <=", "order by calibration_time desc", "id desc");
      assertThat(query.getParamNameValuePairs().values()).contains(sampleTime);
      return calibrationAtBoundary;
    });
    when(noiseRecordMapper.insert(any(NoiseRecord.class))).thenAnswer(invocation -> {
      ((NoiseRecord) invocation.getArgument(0)).setId(778L);
      return 1;
    });

    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(66.0);
    request.setDeviceId("sensor-history");
    request.setEventId("evt-history-boundary");
    request.setTimePoint(sampleTime);

    assertThat(noiseRecordService.createRecord(request, true)).isEqualTo(778L);
    org.mockito.ArgumentCaptor<NoiseRecord> saved =
        org.mockito.ArgumentCaptor.forClass(NoiseRecord.class);
    org.mockito.Mockito.verify(noiseRecordMapper).insert(saved.capture());
    assertThat(saved.getValue().getCalibrationId()).isEqualTo(77L);
    assertThat(saved.getValue().getTimePoint()).isEqualTo(sampleTime);
    assertThat(saved.getValue().getDecibel()).isEqualByComparingTo("68.3");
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

  @Test
  @DisplayName("event-backed offline uploads require the original sample timestamp")
  void offlineEventCannotFallbackToUploadTime() {
    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(60.0);
    request.setDeviceId("sensor-01");
    request.setEventId("offline-event-without-time");

    assertThatThrownBy(() -> noiseRecordService.createRecord(request, true))
        .isInstanceOf(com.example.noise.common.BusinessException.class)
        .hasMessageContaining("必须提供采样 timePoint");
    org.mockito.Mockito.verifyNoInteractions(noiseRecordMapper, calibrationRecordMapper);
  }

  @Test
  @DisplayName("event-level deduplication requires a stable device ID")
  void blankDeviceIdWithEventIdIsRejectedBeforeDatabaseLookup() {
    LocalDateTime storedTime = LocalDateTime.of(2026, 12, 20, 10, 30, 15);
    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(62.0);
    request.setDeviceId("");
    request.setEventId("stable-second-precision-event");
    request.setTimePoint(storedTime.withNano(987_654_321));

    assertThatThrownBy(() -> noiseRecordService.createRecord(request, true))
        .isInstanceOf(com.example.noise.common.BusinessException.class)
        .hasMessageContaining("稳定 deviceId");
    org.mockito.Mockito.verifyNoInteractions(noiseRecordMapper, calibrationRecordMapper);
  }

  @Test
  @DisplayName("legacy sensor records without event IDs retain the non-idempotent SENSOR fallback")
  void blankDeviceIdWithoutEventIdUsesLegacySensorFallback() {
    org.mockito.ArgumentCaptor<NoiseRecord> captured =
        org.mockito.ArgumentCaptor.forClass(NoiseRecord.class);
    when(noiseRecordMapper.insert(any(NoiseRecord.class))).thenAnswer(invocation -> {
      NoiseRecord inserted = invocation.getArgument(0);
      inserted.setId(809L);
      return 1;
    });

    NoiseRecordRequest request = new NoiseRecordRequest();
    request.setLocation("图书馆");
    request.setDecibel(62.0);
    request.setDeviceId("");
    request.setTimePoint(LocalDateTime.of(2026, 12, 20, 10, 30, 15));

    assertThat(noiseRecordService.createRecord(request, true)).isEqualTo(809L);
    org.mockito.Mockito.verify(noiseRecordMapper).insert(captured.capture());
    assertThat(captured.getValue().getDeviceId()).isEqualTo("SENSOR");
    assertThat(captured.getValue().getSourceEventId()).isNull();
  }


}
