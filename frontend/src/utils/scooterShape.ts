export const R_TOP = 'M16 22 L46 22 A17 17 0 0 1 46 56 L73.6 77.1'
export const R_STEM = 'M28 22 L28 74'
export const SCOOTER_TOP = 'M56 18 L74 18 A60 60 0 0 1 76 34 L80 80'
export const SCOOTER_DECK = 'M22 70 L77 70'

export function canMorph() {
  return typeof CSS !== 'undefined' && typeof CSS.supports === 'function' && CSS.supports('d', 'path("M0 0")')
}
