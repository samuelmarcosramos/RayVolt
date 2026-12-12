export type ScooterType = 'Standard' | 'Cargo' | 'Patrol'

export const SCOOTER_TYPES: ScooterType[] = ['Standard', 'Cargo', 'Patrol']

/** The API sends types in lower case (standard); the pages show them as Standard. */
export function typeLabel(type: string): string {
  return SCOOTER_TYPES.find(known => known.toLowerCase() === type.toLowerCase()) ?? type
}
