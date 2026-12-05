import { authFetch } from './http'

export type MetricPoint = {
  time: string
  value: number
}

export type TechMetric = 'API_LATENCY' | 'ERROR_RATE' | 'TELEMETRY_LAG'

export type TechMetricReport = {
  metric: TechMetric
  limit: number
  current: number | null
  broken: boolean
  points: MetricPoint[]
}

export async function getTechMetrics(signal?: AbortSignal): Promise<TechMetricReport[]> {
  const response = await authFetch('/api/metrics/tech', { signal })
  if (!response.ok) {
    throw new Error(`Failed to load the metrics (HTTP ${response.status})`)
  }
  return response.json() as Promise<TechMetricReport[]>
}
