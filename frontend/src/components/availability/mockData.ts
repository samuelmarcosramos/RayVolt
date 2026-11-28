import type { AvailableScooter } from '../../api/availabilityService'
import type { Hub } from '../../api/hubService'

export type MockHub = Hub & {
  lat: number
  lon: number
}

export const MOCK_MINIMUM_BATTERY_PERCENT = 10

export const MOCK_SCOOTER_TYPES = ['Standard', 'Cargo', 'Patrol']

export const MOCK_HUBS: MockHub[] = [
  { id: 1, name: 'Main Gate', lat: 40.612, lon: -8.7175 },
  { id: 2, name: 'Production Hall', lat: 40.606, lon: -8.72 },
  { id: 3, name: 'Warehouse', lat: 40.601, lon: -8.714 },
  { id: 4, name: 'Security Post', lat: 40.61, lon: -8.7135 },
]

const MOCK_FLEET: AvailableScooter[] = [
  { id: 1, type: 'Standard', hubId: 1, status: 'AVAILABLE', batteryPercent: 92 },
  { id: 2, type: 'Standard', hubId: 1, status: 'AVAILABLE', batteryPercent: 64 },
  { id: 3, type: 'Cargo', hubId: 1, status: 'AVAILABLE', batteryPercent: 41 },
  { id: 4, type: 'Standard', hubId: 1, status: 'AVAILABLE', batteryPercent: 6 },
  { id: 5, type: 'Standard', hubId: 2, status: 'AVAILABLE', batteryPercent: 78 },
  { id: 6, type: 'Cargo', hubId: 2, status: 'AVAILABLE', batteryPercent: 55 },
  { id: 7, type: 'Cargo', hubId: 2, status: 'AVAILABLE', batteryPercent: 23 },
  { id: 8, type: 'Standard', hubId: 2, status: 'AVAILABLE', batteryPercent: 100 },
  { id: 9, type: 'Cargo', hubId: 3, status: 'AVAILABLE', batteryPercent: 87 },
  { id: 10, type: 'Cargo', hubId: 3, status: 'AVAILABLE', batteryPercent: 4 },
  { id: 11, type: 'Standard', hubId: 3, status: 'AVAILABLE', batteryPercent: 36 },
  { id: 12, type: 'Patrol', hubId: 4, status: 'AVAILABLE', batteryPercent: 95 },
  { id: 13, type: 'Patrol', hubId: 4, status: 'AVAILABLE', batteryPercent: 71 },
  { id: 14, type: 'Patrol', hubId: 4, status: 'AVAILABLE', batteryPercent: 18 },
]

export const MOCK_AVAILABLE_SCOOTERS: AvailableScooter[] = MOCK_FLEET.filter(
  (scooter) => (scooter.batteryPercent ?? 0) >= MOCK_MINIMUM_BATTERY_PERCENT,
)
