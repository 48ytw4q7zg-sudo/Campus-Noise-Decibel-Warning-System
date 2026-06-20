const MODE_LABELS = {
  RULE_BASED: '业务规则',
  ADAPTIVE: '统计自适应',
  STAT_ADAPTIVE: '统计自适应',
  HYBRID: '混合模型'
}

const DEFAULT_MODE_DISTRIBUTION = {
  RULE_BASED: 0,
  ADAPTIVE: 0,
  HYBRID: 0
}

/**
 * 统一清洗混合模型性能响应，避免页面各自处理空值、字符串数值和 NaN。
 */
function normalizeHybridPerformance(data) {
  if (!data || typeof data !== 'object' || Array.isArray(data)) {
    return null
  }

  const modeDistribution = normalizeModeDistribution(data.modeDistribution)

  return {
    ...data,
    accuracy: finiteNumber(data.accuracy),
    precision: finiteNumber(data.precision),
    recall: finiteNumber(data.recall),
    f1Score: finiteNumber(data.f1Score),
    falsePositiveRate: finiteNumber(data.falsePositiveRate ?? data.fpr),
    modeDistribution,
    totalJudged: finiteNumber(data.totalJudged, sumModeDistribution(modeDistribution))
  }
}

function normalizeModeDistribution(distribution) {
  const result = { ...DEFAULT_MODE_DISTRIBUTION }

  if (Array.isArray(distribution)) {
    distribution.forEach((item) => {
      if (!item || typeof item !== 'object') return
      const key = normalizeModeKey(item.mode || item.name)
      if (!key) return
      result[key] = finiteNumber(item.count ?? item.value ?? item.percentage, 0)
    })
    return result
  }

  if (distribution && typeof distribution === 'object') {
    Object.entries(distribution).forEach(([mode, value]) => {
      const key = normalizeModeKey(mode)
      if (!key) return
      result[key] = finiteNumber(value, 0)
    })
  }

  return result
}

function normalizeModeKey(mode) {
  if (mode === 'STAT_ADAPTIVE') return 'ADAPTIVE'
  if (mode === 'ADAPTIVE' || mode === 'RULE_BASED' || mode === 'HYBRID') return mode
  return null
}

function finiteNumber(value, fallback = null) {
  if (value == null || value === '') return fallback
  const numericValue = Number(value)
  return Number.isFinite(numericValue) ? numericValue : fallback
}

function getHybridModeDistribution(performance) {
  return performance?.modeDistribution || null
}

function getHybridModeCount(performance, mode) {
  const key = normalizeModeKey(mode)
  if (!key) return 0
  return finiteNumber(performance?.modeDistribution?.[key], 0)
}

function getHybridJudgedCount(performance) {
  const explicitTotal = finiteNumber(performance?.totalJudged)
  if (explicitTotal != null) return explicitTotal
  return sumModeDistribution(performance?.modeDistribution)
}

function getHybridModeEntries(performance) {
  const distribution = getHybridModeDistribution(performance)
  if (!distribution) return []

  return Object.entries(distribution)
    .filter(([, value]) => finiteNumber(value, 0) > 0)
    .map(([mode, value]) => ({
      mode,
      label: getHybridModeLabel(mode),
      value: finiteNumber(value, 0)
    }))
}

function getHybridMetric(performance, key, fallback = null, fallbackKey = key) {
  const value = finiteNumber(performance?.[key])
  if (value != null) return value
  return finiteNumber(fallback?.[fallbackKey])
}

function getHybridModeLabel(mode) {
  return MODE_LABELS[mode] || mode || '--'
}

function sumModeDistribution(distribution) {
  if (!distribution || typeof distribution !== 'object') return 0
  return Object.values(distribution).reduce((sum, value) => sum + finiteNumber(value, 0), 0)
}

function formatPercent(value) {
  const percentValue = toPercentValue(value)
  if (percentValue == null) return '--'
  return `${percentValue.toFixed(1)}%`
}

function formatPercentPoint(value) {
  const numericValue = finiteNumber(value)
  if (numericValue == null) return '--'
  return `${numericValue.toFixed(1)}%`
}

function toPercentValue(value, fallback = null) {
  const numericValue = finiteNumber(value)
  if (numericValue == null) return fallback
  return Math.abs(numericValue) <= 1 ? numericValue * 100 : numericValue
}

export {
  formatPercent,
  formatPercentPoint,
  getHybridJudgedCount,
  getHybridMetric,
  getHybridModeCount,
  getHybridModeDistribution,
  getHybridModeEntries,
  getHybridModeLabel,
  normalizeHybridPerformance,
  toPercentValue
}
