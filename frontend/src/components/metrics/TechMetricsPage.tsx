import { useEffect, useMemo, useState } from 'react'
import { Area, AreaChart, CartesianGrid, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { getTechMetrics, type TechMetric, type TechMetricReport } from '../../api/metricsService'
import { formatMetric, formatSlo, formatTime, METRIC_LABELS, toChartPoints, type ChartPoint } from '../../utils/metrics'
import './TechMetricsPage.css'

const REFRESH_MILLIS = 60_000
const DAY_MILLIS = 24 * 60 * 60 * 1000
const AXIS_TEXT = { fill: 'var(--text-muted)', fontSize: 12 }

type DotProps = { cx?: number; cy?: number; index?: number; payload?: ChartPoint }

function lonelyDot({ cx, cy, index, payload }: DotProps) {
  if (!payload?.alone) return <g key={index} />
  return <circle key={index} className="metrics-dot" cx={cx} cy={cy} r={3} />
}

function statusLabel(report: TechMetricReport): string {
  if (report.current === null) return 'No data'
  return report.broken ? 'SLO broken' : 'SLO met'
}

function MetricChart({ report, loadedAt }: { report: TechMetricReport; loadedAt: number }) {
  const { metric, limit, points } = report
  const data = useMemo(() => toChartPoints(points), [points])
  const start = loadedAt - DAY_MILLIS
  const ticks = [0, 4, 8, 12, 16, 20, 24].map((hours) => start + (hours / 24) * DAY_MILLIS)

  return (
    <div className="metrics-chart" role="group" aria-label={`${METRIC_LABELS[metric].name} over the last 24 hours`}>
      <ResponsiveContainer width="100%" height="100%">
        <AreaChart data={data} margin={{ top: 32, right: 24, bottom: 8, left: 8 }}>
          <defs>
            <linearGradient id="metrics-fill" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="var(--primary)" stopOpacity={0.35} />
              <stop offset="100%" stopColor="var(--primary)" stopOpacity={0.04} />
            </linearGradient>
          </defs>
          <CartesianGrid vertical={false} stroke="var(--border)" />
          <XAxis
            dataKey="time"
            type="number"
            domain={[start, loadedAt]}
            ticks={ticks}
            tickFormatter={formatTime}
            tick={AXIS_TEXT}
            tickLine={false}
            axisLine={false}
            tickMargin={10}
          />
          <YAxis
            domain={[0, 'auto']}
            tickFormatter={(value: number) => formatMetric(metric, value)}
            tick={AXIS_TEXT}
            tickLine={false}
            axisLine={false}
            width={72}
          />
          <Tooltip
            isAnimationActive={false}
            cursor={{ stroke: 'var(--text-muted)', strokeDasharray: '4 4' }}
            content={({ active, payload }) => {
              const point = payload?.[0]?.payload as ChartPoint | undefined
              if (!active || !point || point.value === null) return null
              return (
                <div className="metrics-tooltip">
                  {formatMetric(metric, point.value)} · {formatTime(point.time)}
                </div>
              )
            }}
          />
          <Area
            dataKey="value"
            type="monotone"
            stroke="var(--primary)"
            strokeWidth={2}
            fill="url(#metrics-fill)"
            dot={lonelyDot}
            activeDot={{ r: 5, fill: 'var(--primary)', stroke: 'var(--surface)', strokeWidth: 2 }}
            isAnimationActive={false}
          />
          <ReferenceLine
            y={limit}
            ifOverflow="extendDomain"
            stroke="var(--text-muted)"
            strokeWidth={2}
            strokeDasharray="6 6"
            label={{
              value: `SLO ${formatSlo(metric, limit)}`,
              position: 'insideBottomLeft',
              fill: 'var(--text)',
              fontSize: 13,
              fontWeight: 700,
            }}
          />
        </AreaChart>
      </ResponsiveContainer>
      {points.length === 0 && <p className="metrics-chart-empty">No data in the last 24 hours.</p>}
    </div>
  )
}

function TechMetricsPage() {
  const [reports, setReports] = useState<TechMetricReport[]>([])
  const [loadedAt, setLoadedAt] = useState(0)
  const [loadError, setLoadError] = useState(false)
  const [selectedMetric, setSelectedMetric] = useState<TechMetric>('API_LATENCY')

  useEffect(() => {
    const controller = new AbortController()
    const load = () =>
      getTechMetrics(controller.signal)
        .then((loaded) => {
          setReports(loaded)
          setLoadedAt(Date.now())
          setLoadError(false)
        })
        .catch(() => {
          if (!controller.signal.aborted) setLoadError(true)
        })
    void load()
    const timer = setInterval(load, REFRESH_MILLIS)
    return () => {
      clearInterval(timer)
      controller.abort()
    }
  }, [])

  const selected = reports.find((report) => report.metric === selectedMetric)

  return (
    <section className="metrics" aria-labelledby="metrics-title">
      <header className="metrics-header">
        <p className="eyebrow">Last 24 hours</p>
        <h1 id="metrics-title">Service levels.</h1>
        <p className="intro">See if the service meets its targets. Pick a metric to see its day.</p>
      </header>

      {loadError && (
        <p className="error-message" role="alert">
          Metrics are not available right now. Try again later.
        </p>
      )}

      {!loadError && !selected && <p className="empty">Loading the metrics…</p>}

      {!loadError && selected && (
        <div className="metrics-layout">
          <MetricChart report={selected} loadedAt={loadedAt} />
          <aside className="metrics-panel">
            <h2>Against the SLOs</h2>
            <ul className="metrics-list" aria-label="Tech metrics">
              {reports.map((report) => (
                <li key={report.metric}>
                  <button
                    type="button"
                    className={report.broken ? 'metrics-item metrics-item--broken' : 'metrics-item'}
                    aria-pressed={report.metric === selectedMetric}
                    onClick={() => setSelectedMetric(report.metric)}
                  >
                    <span className="metrics-item-name">{METRIC_LABELS[report.metric].name}</span>
                    <span className="metrics-item-status">{statusLabel(report)}</span>
                    <span className="metrics-item-value">
                      {report.current === null ? '—' : formatMetric(report.metric, report.current)}
                    </span>
                    <span className="metrics-item-slo">SLO {formatSlo(report.metric, report.limit)}</span>
                  </button>
                </li>
              ))}
            </ul>
            <p className="metrics-panel-note">{METRIC_LABELS[selected.metric].description}</p>
          </aside>
        </div>
      )}
    </section>
  )
}

export default TechMetricsPage
