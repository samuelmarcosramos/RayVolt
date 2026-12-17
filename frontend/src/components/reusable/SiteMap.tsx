import { divIcon, latLngBounds } from 'leaflet'
import { Circle, CircleMarker, MapContainer, Marker, Pane, Polygon, TileLayer, Tooltip } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import { HUB_RADIUS_METERS, SITE_OUTLINE, WORLD_RING } from '../../utils/siteArea'
import './SiteMap.css'

export type MapHub = {
  id: number
  name: string
  lat: number
  lon: number
  count: number
  countLabel: string
}

export type MapScooter = {
  id: number
  lat: number
  lon: number
  label: string
  alert: boolean
}

export type MapZone = {
  id: number
  name: string
  lat: number
  lon: number
  radiusMeters: number
  label: string
}

type SiteMapProps = {
  hubs: MapHub[]
  scooters?: MapScooter[]
  zones?: MapZone[]
  selectedHubId: number | null
  onSelect: (hubId: number | null) => void
}

function escapeHtml(text: string) {
  return text.replace(/[&<>"']/g, (char) => `&#${char.charCodeAt(0)};`)
}

function hubIcon(hub: MapHub, selected: boolean) {
  const classes = ['map-hub']
  if (hub.count === 0) classes.push('map-hub--empty')
  if (selected) classes.push('map-hub--selected')
  return divIcon({
    className: 'map-hub-icon',
    iconSize: [140, 64],
    iconAnchor: [70, 20],
    html: `<span class="${classes.join(' ')}"><span class="map-hub-count">${hub.count}</span><span class="map-hub-name">${escapeHtml(hub.name)}</span></span>`,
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
  if (hub.count === 0) classes.push('hub-zone--empty')
  if (selected) classes.push('hub-zone--selected')
  return classes.join(' ')
}

function SiteMap({ hubs, scooters = [], zones = [], selectedHubId, onSelect }: SiteMapProps) {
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
        <Polygon positions={[WORLD_RING, SITE_OUTLINE]} interactive={false} className="site-mask" />
        <Polygon positions={SITE_OUTLINE} interactive={false} className="site-outline" />
        {zones.map((zone) => (
          <Circle
            key={`speed-zone-${zone.id}-${zone.label}`}
            center={[zone.lat, zone.lon]}
            radius={zone.radiusMeters}
            className="speed-zone"
          >
            <Tooltip permanent direction="center" className="speed-zone-label">
              {zone.label}
            </Tooltip>
          </Circle>
        ))}
        {hubs.map((hub) => {
          const selected = selectedHubId === hub.id
          return (
            <Circle
              key={`zone-${hub.id}-${selected}-${hub.count === 0}`}
              center={[hub.lat, hub.lon]}
              radius={HUB_RADIUS_METERS}
              className={hubZoneClass(hub, selected)}
              eventHandlers={{ click: () => onSelect(selected ? null : hub.id) }}
            />
          )
        })}
        {hubs.map((hub) => {
          const selected = selectedHubId === hub.id
          return (
            <Marker
              key={`hub-${hub.id}-${hub.countLabel}`}
              position={[hub.lat, hub.lon]}
              icon={hubIcon(hub, selected)}
              title={`${hub.name}, ${hub.countLabel}`}
              alt={`${hub.name}, ${hub.countLabel}`}
              keyboard
              eventHandlers={{ click: () => onSelect(selected ? null : hub.id) }}
            />
          )
        })}
        <Pane name="scooters" style={{ zIndex: 640 }}>
          {scooters.map((scooter) => (
            <CircleMarker
              key={`scooter-${scooter.id}-${scooter.alert}`}
              center={[scooter.lat, scooter.lon]}
              radius={7}
              className={scooter.alert ? 'map-scooter map-scooter--alert' : 'map-scooter'}
            >
              <Tooltip direction="top" offset={[0, -8]}>
                {scooter.label}
              </Tooltip>
            </CircleMarker>
          ))}
        </Pane>
      </MapContainer>
    </div>
  )
}

export default SiteMap
