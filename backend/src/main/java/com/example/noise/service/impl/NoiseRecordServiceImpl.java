package com.example.noise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.example.noise.common.BusinessException;
import com.example.noise.entity.AreaConfig;
import com.example.noise.entity.CalibrationRecord;
import com.example.noise.entity.NoiseRecord;
import com.example.noise.entity.ThresholdRule;
import com.example.noise.entity.dto.NoiseRecordBatchDTO;
import com.example.noise.entity.dto.NoiseRecordRequest;
import com.example.noise.entity.dto.NoiseLatestVO;
import com.example.noise.mapper.CalibrationRecordMapper;
import com.example.noise.mapper.NoiseRecordMapper;
import com.example.noise.service.NoiseRecordService;
import com.example.noise.service.ThresholdService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 噪声记录 Service 实现 — P0-2 噪声数据采集与存储
 */
@Service
public class NoiseRecordServiceImpl implements NoiseRecordService {

  /** 四大功能区及其稳定展示顺序（仪表盘与模拟器共用单一权威源） */
  private static final List<String> AREAS = List.of("图书馆", "食堂", "操场", "宿舍");

  /** 合法的四大功能区；Set 仅用于 O(1) 输入校验，不参与展示排序。 */
  private static final Set<String> VALID_LOCATIONS = Set.copyOf(AREAS);

  /** 分贝值下限 */
  private static final double DECIBEL_MIN = 20.0;

  /** 分贝值上限 */
  private static final double DECIBEL_MAX = 120.0;

  /** 批量导入单次上限 */
  private static final int BATCH_MAX_SIZE = 5000;

  /** 分页查询最大 pageSize */
  private static final int PAGE_SIZE_MAX = 100;

  /** 默认判断模型 */
  private static final String DEFAULT_JUDGED_BY_MODEL = "RULE_BASED";

  /** 管理员录入设备ID前缀 */
  private static final String MANUAL_DEVICE_PREFIX = "MANUAL_";

  /** 传感器默认设备ID */
  private static final String SENSOR_DEFAULT_DEVICE_ID = "SENSOR";

  /** 排序字段白名单：API 字段名 → Lambda 列映射 */
  private static final Map<String, SFunction<NoiseRecord, ?>> SORT_COLUMN_MAP = Map.of(
      "time_point", NoiseRecord::getTimePoint,
      "decibel", NoiseRecord::getDecibel,
      "create_time", NoiseRecord::getCreateTime
  );

  private final NoiseRecordMapper noiseRecordMapper;
  private final CalibrationRecordMapper calibrationRecordMapper;
  private final ThresholdService thresholdService;

  public NoiseRecordServiceImpl(NoiseRecordMapper noiseRecordMapper,
                                CalibrationRecordMapper calibrationRecordMapper,
                                ThresholdService thresholdService) {
    this.noiseRecordMapper = noiseRecordMapper;
    this.calibrationRecordMapper = calibrationRecordMapper;
    this.thresholdService = thresholdService;
  }

  @Override
  public Long createRecord(NoiseRecordRequest req, boolean isSensor) {
    // 校验功能区合法性
    if (req.getLocation() == null || !VALID_LOCATIONS.contains(req.getLocation())) {
      throw new BusinessException(2002, "功能区不存在");
    }

    // 校验分贝值范围
    if (req.getDecibel() == null
        || !Double.isFinite(req.getDecibel())
        || req.getDecibel() < DECIBEL_MIN
        || req.getDecibel() > DECIBEL_MAX) {
      throw new BusinessException(2004, "分贝值不在合法范围内（20.0-120.0）");
    }

    boolean hasStableEventId = req.getEventId() != null && !req.getEventId().isBlank();
    String sourceEventId = hasStableEventId ? req.getEventId().trim() : null;
    // Validate the stable event key before the timestamp requirement so malformed
    // identifiers are rejected for their own contract violation, without ambiguity.
    if (isSensor && sourceEventId != null
        && !sourceEventId.matches("[A-Za-z0-9._:-]{1,80}")) {
      throw new BusinessException(2005, "eventId 格式不合法（长度 1-80，仅允许字母、数字及 . _ : -）");
    }
    if (isSensor && sourceEventId != null && req.getTimePoint() == null) {
      throw new BusinessException(2005,
          "离线补传事件必须提供采样 timePoint；不能使用上传时间选择历史校准记录");
    }
    if (isSensor && sourceEventId != null
        && (req.getDeviceId() == null || req.getDeviceId().isBlank())) {
      throw new BusinessException(2005,
          "携带 eventId 的传感器事件必须提供稳定 deviceId，不能使用共享 fallback 身份去重");
    }
    // The schema stores DATETIME at second precision. Normalize before every
    // idempotency comparison, calibration lookup and insert to make replays stable.
    LocalDateTime sampleTime = (req.getTimePoint() != null ? req.getTimePoint() : LocalDateTime.now())
        .withNano(0);
    BigDecimal rawDecibel = BigDecimal.valueOf(req.getDecibel()).setScale(1, RoundingMode.HALF_UP);

    // 双通道 deviceId 处理。Header 会在 Controller DTO 校验之后覆盖 body 字段，
    // 因此在服务层再次验证，避免超长/非法 X-Device-Id 绕过 @Valid。
    String deviceId;
    if (isSensor) {
      deviceId = req.getDeviceId() != null && !req.getDeviceId().isBlank()
          ? req.getDeviceId().trim() : SENSOR_DEFAULT_DEVICE_ID;
      if (!deviceId.matches("[A-Za-z0-9._:-]{1,50}")) {
        throw new BusinessException(2005, "deviceId 格式不合法（长度 1-50，仅允许字母、数字及 . _ : -）");
      }
      if (sourceEventId != null) {
        NoiseRecord existing = noiseRecordMapper.selectOne(new LambdaQueryWrapper<NoiseRecord>()
            .eq(NoiseRecord::getDeviceId, deviceId)
            .eq(NoiseRecord::getSourceEventId, sourceEventId)
            .last("LIMIT 1"));
        if (existing != null) {
          assertSameSensorEventPayload(existing, req.getLocation(), rawDecibel,
              sampleTime, req.getTimePoint() != null);
          return existing.getId();
        }
      }
    } else {
      deviceId = MANUAL_DEVICE_PREFIX + System.currentTimeMillis();
    }
    BigDecimal offset = BigDecimal.ZERO.setScale(2);
    Long calibrationId = null;
    if (isSensor) {
      // Offline samples are calibrated against the latest calibration that existed
      // at sample time, not a newer calibration created before the backlog was uploaded.
      CalibrationRecord calibration = calibrationRecordMapper.selectOne(
          new LambdaQueryWrapper<CalibrationRecord>()
              .eq(CalibrationRecord::getDeviceId, deviceId)
              .eq(CalibrationRecord::getLocation, req.getLocation())
              .le(CalibrationRecord::getCalibrationTime, sampleTime)
              .orderByDesc(CalibrationRecord::getCalibrationTime)
              // DATETIME has second precision; use the auto-increment id as a stable tie-breaker.
              .orderByDesc(CalibrationRecord::getId)
              .last("LIMIT 1"));
      if (calibration != null) {
        offset = calibration.getOffsetDb() == null ? BigDecimal.ZERO : calibration.getOffsetDb();
        calibrationId = calibration.getId();
      }
    }
    BigDecimal calibratedDecibel = rawDecibel.add(offset).setScale(1, RoundingMode.HALF_UP);
    if (calibratedDecibel.compareTo(BigDecimal.valueOf(DECIBEL_MIN)) < 0
        || calibratedDecibel.compareTo(BigDecimal.valueOf(DECIBEL_MAX)) > 0) {
      throw new BusinessException(2004, "校准后的分贝值超出合法范围（20.0-120.0）");
    }

    // 组装实体：保留原始读数、校准记录和偏移，审计时可还原实际计算值。
    NoiseRecord record = new NoiseRecord();
    record.setLocation(req.getLocation());
    record.setRawDecibel(rawDecibel);
    record.setCalibrationId(calibrationId);
    record.setCalibrationOffsetDb(offset);
    record.setDecibel(calibratedDecibel);
    record.setTimePoint(sampleTime);
    record.setDeviceId(deviceId);
    record.setSourceEventId(sourceEventId);

    // 默认值：未判断异常状态，使用基于规则的模型
    record.setIsAbnormal(null);
    record.setJudgedByModel(DEFAULT_JUDGED_BY_MODEL);

    try {
      noiseRecordMapper.insert(record);
    } catch (org.springframework.dao.DuplicateKeyException duplicate) {
      if (isSensor && record.getSourceEventId() != null) {
        NoiseRecord replay = noiseRecordMapper.selectOne(new LambdaQueryWrapper<NoiseRecord>()
            .eq(NoiseRecord::getDeviceId, deviceId)
            .eq(NoiseRecord::getSourceEventId, record.getSourceEventId())
            .last("LIMIT 1"));
        if (replay != null) {
          assertSameSensorEventPayload(replay, record.getLocation(), record.getRawDecibel(),
              sampleTime, req.getTimePoint() != null);
          return replay.getId();
        }
      }
      throw duplicate;
    }
    return record.getId();
  }

  private void assertSameSensorEventPayload(NoiseRecord existing, String location,
                                             BigDecimal rawDecibel, LocalDateTime requestedTimePoint,
                                             boolean compareTimePoint) {
    BigDecimal existingRaw = existing.getRawDecibel() != null
        ? existing.getRawDecibel() : existing.getDecibel();
    boolean samePayload = Objects.equals(existing.getLocation(), location)
        && existingRaw != null && existingRaw.compareTo(rawDecibel) == 0;
    if (compareTimePoint) {
      samePayload = samePayload && Objects.equals(existing.getTimePoint(), requestedTimePoint);
    }
    if (!samePayload) {
      throw new BusinessException(2005, "同一 eventId 已存在，但本次采样内容不一致；请为新采样生成新的 eventId");
    }
  }

  @Override
  public Map<String, Integer> batchCreate(NoiseRecordBatchDTO batch) {
    // 校验批量上限
    if (batch.getRecords() == null || batch.getRecords().size() > BATCH_MAX_SIZE) {
      throw new BusinessException(5001, "批量数据超限");
    }

    int successCount = 0;
    int failCount = 0;

    for (NoiseRecordRequest req : batch.getRecords()) {
      try {
        // 复用单条创建逻辑（管理员通道）
        createRecord(req, false);
        successCount++;
      } catch (BusinessException e) {
        // 单条校验失败不影响其他记录，仅计数
        failCount++;
      }
    }

    Map<String, Integer> result = new HashMap<>();
    result.put("successCount", successCount);
    result.put("failCount", failCount);
    return result;
  }

  @Override
  public List<NoiseLatestVO> getLatestPerArea() {
    List<NoiseLatestVO> result = new ArrayList<>(AREAS.size());

    // 批量查所有功能区的最新一条噪声记录（一条 SQL）
    List<NoiseRecord> latestRecords = noiseRecordMapper.selectLatestPerArea();
    Map<String, NoiseRecord> latestMap = new HashMap<>();
    for (NoiseRecord r : latestRecords) {
      latestMap.put(r.getLocation(), r);
    }

    // 批量预加载阈值规则，避免 N+1 查询
    LambdaQueryWrapper<ThresholdRule> ruleWrapper = new LambdaQueryWrapper<>();
    ruleWrapper.eq(ThresholdRule::getStatus, 1);
    List<ThresholdRule> allRules = noiseRecordMapper.selectThresholdRulesBatch();
    // 构造 (location, timeSegment) → thresholdValue 快速查找表
    String currentSegment = getCurrentTimeSegmentForThreshold();
    Map<String, Integer> thresholdMap = new HashMap<>();
    for (ThresholdRule rule : allRules) {
      if (currentSegment.equals(rule.getTimeSegment())) {
        thresholdMap.put(rule.getLocation(), rule.getThresholdValue());
      }
    }

    // 批量预加载 area_config 默认阈值兜底
    LambdaQueryWrapper<AreaConfig> areaWrapper = new LambdaQueryWrapper<>();
    List<AreaConfig> allAreas = noiseRecordMapper.selectAreaConfigsBatch();
    Map<String, Integer> areaDefaultMap = new HashMap<>();
    for (AreaConfig ac : allAreas) {
      if (ac.getDefaultThreshold() != null) {
        areaDefaultMap.put(ac.getAreaName(), ac.getDefaultThreshold());
      }
    }

    for (String area : AREAS) {
      NoiseRecord record = latestMap.get(area);
      if (record != null) {
        NoiseLatestVO vo = new NoiseLatestVO();
        vo.setId(record.getId());
        vo.setLocation(record.getLocation());
        vo.setDecibel(record.getDecibel());
        vo.setTimePoint(record.getTimePoint());
        // 三级兜底：threshold_rule → area_config.default → 55
        Integer tv = thresholdMap.get(area);
        if (tv == null) {
          tv = areaDefaultMap.getOrDefault(area, 55);
        }
        vo.setThresholdValue(tv);
        vo.setIsAbnormal(record.getIsAbnormal());
        result.add(vo);
      } else {
        result.add(null);
      }
    }

    return result;
  }

  /** 获取当前时段标签用于阈值匹配 */
  private String getCurrentTimeSegmentForThreshold() {
    LocalTime now = LocalTime.now();
    if (!now.isBefore(LocalTime.of(7, 30)) && now.isBefore(LocalTime.of(8, 0))) return "早读";
    if (!now.isBefore(LocalTime.of(8, 0)) && now.isBefore(LocalTime.of(12, 0))) return "上课";
    if (!now.isBefore(LocalTime.of(12, 0)) && now.isBefore(LocalTime.of(14, 0))) return "午休";
    if (!now.isBefore(LocalTime.of(14, 0)) && now.isBefore(LocalTime.of(18, 0))) return "上课";
    if (!now.isBefore(LocalTime.of(18, 0)) && now.isBefore(LocalTime.of(22, 0))) return "活动/晚自修";
    return "夜间静校";
  }

  private void validatePage(IPage<?> page) {
    if (page == null || page.getCurrent() < 1) {
      throw new BusinessException(400, "pageNum 必须是大于等于 1 的整数");
    }
    if (page.getSize() < 1 || page.getSize() > PAGE_SIZE_MAX) {
      throw new BusinessException(400, "pageSize 必须在 1-" + PAGE_SIZE_MAX + " 之间");
    }
  }

  @Override
  public IPage<NoiseRecord> queryPage(IPage<NoiseRecord> page, String location,
                                       String dateFrom, String dateTo,
                                       Double minDb, Double maxDb,
                                       Integer isAbnormal, String sortBy,
                                       String sortOrder) {
    validatePage(page);
    LambdaQueryWrapper<NoiseRecord> wrapper = new LambdaQueryWrapper<>();

    // 功能区筛选
    if (location != null && !location.isEmpty()) {
      wrapper.eq(NoiseRecord::getLocation, location);
    }

    // 分贝范围筛选
    if (minDb != null) {
      wrapper.ge(NoiseRecord::getDecibel, BigDecimal.valueOf(minDb));
    }
    if (maxDb != null) {
      wrapper.le(NoiseRecord::getDecibel, BigDecimal.valueOf(maxDb));
    }

    // 时间范围筛选
    if (dateFrom != null && !dateFrom.isEmpty()) {
      wrapper.ge(NoiseRecord::getTimePoint, LocalDateTime.parse(dateFrom.contains("T") ? dateFrom : dateFrom + "T00:00:00"));
    }
    if (dateTo != null && !dateTo.isEmpty()) {
      wrapper.le(NoiseRecord::getTimePoint, LocalDateTime.parse(dateTo.contains("T") ? dateTo : dateTo + "T23:59:59"));
    }

    // 异常状态筛选
    if (isAbnormal != null) {
      wrapper.eq(NoiseRecord::getIsAbnormal, isAbnormal);
    }

    // 排序字段白名单校验 → null/空值/未知字段均默认 time_point。
    String normalizedSortBy = sortBy == null ? "" : sortBy.trim();
    SFunction<NoiseRecord, ?> sortColumn = SORT_COLUMN_MAP.getOrDefault(
        normalizedSortBy.isEmpty() ? "time_point" : normalizedSortBy,
        NoiseRecord::getTimePoint
    );
    if ("ASC".equalsIgnoreCase(sortOrder)) {
      wrapper.orderByAsc(sortColumn);
    } else {
      wrapper.orderByDesc(sortColumn);
    }

    return noiseRecordMapper.selectPage(page, wrapper);
  }

  @Override
  public NoiseRecord getDetail(Long id) {
    NoiseRecord record = noiseRecordMapper.selectById(id);
    if (record == null) {
      throw new BusinessException(2003, "噪声记录不存在");
    }
    return record;
  }

  @Override
  public IPage<NoiseRecord> searchAdvanced(IPage<NoiseRecord> page, String keyword,
                                            String noiseType, String location,
                                            String dateFrom, String dateTo,
                                            Double minDb, Double maxDb,
                                            Integer isAbnormal, String sortBy,
                                            String sortOrder) {
    validatePage(page);
    LambdaQueryWrapper<NoiseRecord> wrapper = new LambdaQueryWrapper<>();

    // 关键字：deviceId 模糊匹配
    if (keyword != null && !keyword.isEmpty()) {
      wrapper.like(NoiseRecord::getDeviceId, keyword);
    }

    // 噪声类型筛选（P2 预留）
    if (noiseType != null && !noiseType.isEmpty()) {
      wrapper.eq(NoiseRecord::getNoiseType, noiseType);
    }

    // 功能区筛选
    if (location != null && !location.isEmpty()) {
      wrapper.eq(NoiseRecord::getLocation, location);
    }

    // 分贝范围筛选
    if (minDb != null) {
      wrapper.ge(NoiseRecord::getDecibel, BigDecimal.valueOf(minDb));
    }
    if (maxDb != null) {
      wrapper.le(NoiseRecord::getDecibel, BigDecimal.valueOf(maxDb));
    }

    // 时间范围筛选
    if (dateFrom != null && !dateFrom.isEmpty()) {
      wrapper.ge(NoiseRecord::getTimePoint, LocalDateTime.parse(dateFrom.contains("T") ? dateFrom : dateFrom + "T00:00:00"));
    }
    if (dateTo != null && !dateTo.isEmpty()) {
      wrapper.le(NoiseRecord::getTimePoint, LocalDateTime.parse(dateTo.contains("T") ? dateTo : dateTo + "T23:59:59"));
    }

    // 异常状态筛选
    if (isAbnormal != null) {
      wrapper.eq(NoiseRecord::getIsAbnormal, isAbnormal);
    }

    // 排序字段白名单校验 → null/空值/未知字段均默认 time_point。
    String normalizedSortBy = sortBy == null ? "" : sortBy.trim();
    SFunction<NoiseRecord, ?> sortColumn = SORT_COLUMN_MAP.getOrDefault(
        normalizedSortBy.isEmpty() ? "time_point" : normalizedSortBy,
        NoiseRecord::getTimePoint
    );
    if ("ASC".equalsIgnoreCase(sortOrder)) {
      wrapper.orderByAsc(sortColumn);
    } else {
      wrapper.orderByDesc(sortColumn);
    }

    return noiseRecordMapper.selectPage(page, wrapper);
  }

  @Override
  public List<NoiseRecord> exportRecords(String location, String dateFrom, String dateTo,
                                          Double minDb, Double maxDb, Integer isAbnormal) {
    LambdaQueryWrapper<NoiseRecord> wrapper = new LambdaQueryWrapper<>();

    // 功能区筛选
    if (location != null && !location.isEmpty()) {
      wrapper.eq(NoiseRecord::getLocation, location);
    }

    // 分贝范围筛选
    if (minDb != null) {
      wrapper.ge(NoiseRecord::getDecibel, BigDecimal.valueOf(minDb));
    }
    if (maxDb != null) {
      wrapper.le(NoiseRecord::getDecibel, BigDecimal.valueOf(maxDb));
    }

    // 时间范围筛选
    if (dateFrom != null && !dateFrom.isEmpty()) {
      wrapper.ge(NoiseRecord::getTimePoint, LocalDateTime.parse(dateFrom.contains("T") ? dateFrom : dateFrom + "T00:00:00"));
    }
    if (dateTo != null && !dateTo.isEmpty()) {
      wrapper.le(NoiseRecord::getTimePoint, LocalDateTime.parse(dateTo.contains("T") ? dateTo : dateTo + "T23:59:59"));
    }

    // 异常状态筛选
    if (isAbnormal != null) {
      wrapper.eq(NoiseRecord::getIsAbnormal, isAbnormal);
    }

    wrapper.orderByDesc(NoiseRecord::getTimePoint);

    // 先查总数，超 10000 抛异常
    Long count = noiseRecordMapper.selectCount(wrapper);
    if (count > 10000) {
      throw new BusinessException(5001, "导出数据量超过上限（10000条），请缩小筛选范围");
    }

    // 不分页，上限 10000 条已校验
    wrapper.last("LIMIT 10000");
    return noiseRecordMapper.selectList(wrapper);
  }

  /**
   * 模拟器定时生成噪声数据（每 5 分钟）
   * 随机选功能区，生成 35.0-85.0 dB(A) 的模拟数据
   */
  @Scheduled(fixedRate = 300000)
  public void generateSimulatedData() {
    String location = AREAS.get(ThreadLocalRandom.current().nextInt(AREAS.size()));
    BigDecimal decibel = BigDecimal.valueOf(
        35.0 + ThreadLocalRandom.current().nextDouble() * 50.0)
        .setScale(1, RoundingMode.HALF_UP);

    NoiseRecord record = new NoiseRecord();
    record.setLocation(location);
    record.setDecibel(decibel);
    record.setTimePoint(LocalDateTime.now());
    record.setDeviceId("SIMULATOR");
    record.setIsAbnormal(null); // 待业务规则判断
    record.setJudgedByModel("RULE_BASED");
    noiseRecordMapper.insert(record);

    // 自动触发混合模型判断
    try {
      thresholdService.autoJudgeWithHybrid(record);
    } catch (Exception e) {
      // 判断失败不阻塞模拟生成
    }
  }
}
