import type { HubSummary } from '../../utils/fleet'

type HubCardsProps = {
  summaries: HubSummary[]
  selected: number | null
  onSelect: (hubId: number | null) => void
}

function HubCards({ summaries, selected, onSelect }: HubCardsProps) {
  return (
    <div className="hub-cards" role="group" aria-label="Filter by hub">
      {summaries.map(({ hub, total, line }) => (
        <button
          key={hub.id}
          type="button"
          className="hub-card"
          aria-pressed={selected === hub.id}
          onClick={() => onSelect(selected === hub.id ? null : hub.id)}
        >
          <span className="hub-card-name">{hub.name}</span>
          <span className="hub-card-total">{total}</span>
          <span className="hub-card-line">{line}</span>
        </button>
      ))}
    </div>
  )
}

export default HubCards
