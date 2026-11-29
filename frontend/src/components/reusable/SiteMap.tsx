import { divIcon, latLngBounds } from 'leaflet'
import { Circle, MapContainer, Marker, Polygon, TileLayer } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import { HUB_RADIUS_METERS, SITE_OUTLINE, WORLD_RING } from './siteArea'

export type MapHub = {
  id: number
  name: string
  lat: number
  lon: number
  available: number
}

type SiteMapProps = {
  hubs: MapHub[]
  selectedHubId: number | null
  onSelect: (hubId: number | null) => void
}

function availableLabel(count: number) {
  return `${count} available ${count === 1 ? 'scooter' : 'scooters'}`
}

function escapeHtml(text: string) {
  return text.replace(/[&<>"']/g, (char) => `&#${char.charCodeAt(0)};`)
}

function hubIcon(hub: MapHub, selected: boolean) {
  const classes = ['map-hub']
  if (hub.available === 0) classes.push('map-hub--empty')
  if (selected) classes.push('map-hub--selected')
  return divIcon({
    className: 'map-hub-icon',
    iconSize: [140, 64],
    iconAnchor: [70, 20],
    html: `<span class="${classes.join(' ')}"><span class="map-hub-count">${hub.available}</span><span class="map-hub-name">${escapeHtml(hub.name)}</span></span>`,
  })
}

const SITE_BOUNDS = latLngBounds(SITE_OUTLINE)
const PADDED_BOUNDS = SITE_BOUNDS.pad(0.4)
const PAN_LIMIT = latLngBounds(
  PADDED_BOUNDS.getSouthWest(),
  [PADDED_BOUNDS.getNorth(), SITE_BOUNDS.getEast() + (SITE_BOUNDS.getEast() - SITE_BOUNDS.getWest()) * 1.2],
)

function hubZoneClass(hub: MapHub, selected: boolean) {
  const classes = ['hub-zone']
  if (hub.available === 0) classes.push('hub-zone--empty')
  if (selected) classes.push('hub-zone--selected')
  return classes.join(' ')
}

function SiteMap({ hubs, selectedHubId, onSelect }: SiteMapProps) {
  return (
    <div className="site-map" role="group" aria-label="Valdren Works site map">
      <MapContainer
        bounds={SITE_BOUNDS}
        boundsOptions={{ padding: [24, 24] }}
        maxBounds={PAN_LIMIT}
        maxBoundsViscosity={1}
        minZoom={15}
        scrollWheelZoom={false}
        className="site-map-leaflet"
      >
        <TileLayer
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        />
        <Polygon positions={[WORLD_RING, SITE_OUTLINE]} interactive={false} pathOptions={{ className: 'site-mask' }} />
        <Polygon positions={SITE_OUTLINE} interactive={false} pathOptions={{ className: 'site-outline' }} />
        {hubs.map((hub) => {
          const selected = selectedHubId === hub.id
          return (
            <Circle
              key={`zone-${hub.id}-${selected}-${hub.available === 0}`}
              center={[hub.lat, hub.lon]}
              radius={HUB_RADIUS_METERS}
              pathOptions={{ className: hubZoneClass(hub, selected) }}
              eventHandlers={{ click: () => onSelect(selected ? null : hub.id) }}
            />
          )
        })}
        {hubs.map((hub) => {
          const selected = selectedHubId === hub.id
          return (
            <Marker
              key={hub.id}
              position={[hub.lat, hub.lon]}
              icon={hubIcon(hub, selected)}
              title={`${hub.name}, ${availableLabel(hub.available)}`}
              alt={`${hub.name}, ${availableLabel(hub.available)}`}
              keyboard
              eventHandlers={{ click: () => onSelect(selected ? null : hub.id) }}
            />
          )
        })}
      </MapContainer>
    </div>
  )
}

export default SiteMap
