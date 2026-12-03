import type { MetricPoint, TechMetric } from '../api/metricsService'

const STEP_MILLIS = 5 * 60 * 1000

export type ChartPoint = {
  time: number
  value: number | null
  alone: boolean
}

export const METRIC_LABELS: Record<TechMetric, { name: string; description: string }> = {
  API_LATENCY: { name: 'API latency', description: '95% of the requests answer within this time.' },
  ERROR_RATE: { name: 'Error rate', description: 'Share of the requests that fail with a server error (5xx).' },
  TELEMETRY_LAG: {
    name: 'Telemetry lag',
    description: '95% of the scooter readings are saved within this time after being sent.',
  },
}

function shortNumber(value: number, decimals: number): string {
  return String(Number(value.toFixed(decimals)))
}

export function formatMetric(metric: TechMetric, value: number): string {
  if (metric === 'ERROR_RATE') return `${shortNumber(value * 100, 2)}%`
  return value < 1 ? `${shortNumber(value * 1000, 0)} ms` : `${shortNumber(value, 2)} s`
}

export function formatSlo(metric: TechMetric, limit: number): string {
  return `${metric === 'ERROR_RATE' ? '<' : '≤'} ${formatMetric(metric, limit)}`
}

export function formatTime(time: number): string {
  return new Date(time).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })
}

export function toChartPoints(points: MetricPoint[]): ChartPoint[] {
  const times = points.map((point) => Date.parse(point.time))
  const isGap = (from: number, to: number) => !(times[to] - times[from] <= STEP_MILLIS * 1.5)
  return points.flatMap((point, index) => {
    const gapBefore = isGap(index - 1, index)
    const gapAfter = isGap(index, index + 1)
    const chartPoint = { time: times[index], value: point.value, alone: gapBefore && gapAfter }
    return gapAfter ? [chartPoint, { time: times[index] + 1, value: null, alone: false }] : [chartPoint]
  })
}
