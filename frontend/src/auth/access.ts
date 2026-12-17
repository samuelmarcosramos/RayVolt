import type { Role } from '../api/authService'

export type Page = { path: string; label: string; roles: Role[] }

const ALL: Role[] = ['USER', 'OPERATOR', 'TECHNICIAN', 'CLIENT_MANAGER', 'ADMIN']

/** Which role sees which page. Matches the backend rules in SecurityConfig.accessRules. */
export const PAGES: Page[] = [
  { path: '/', label: 'Home', roles: ALL },
  { path: '/trips', label: 'My trips', roles: ['USER'] },
  { path: '/wallet', label: 'Company card', roles: ['USER'] },
  { path: '/availability', label: 'Find a scooter', roles: ['USER'] },
  { path: '/fleet', label: 'Fleet', roles: ['OPERATOR', 'TECHNICIAN', 'CLIENT_MANAGER'] },
  { path: '/technician/tickets', label: 'Technician tickets', roles: ['TECHNICIAN'] },
  { path: '/hubs', label: 'Hubs', roles: ['OPERATOR'] },
  { path: '/metrics', label: 'Metrics', roles: ['CLIENT_MANAGER', 'ADMIN'] },
  { path: '/rules', label: 'Rules', roles: ['CLIENT_MANAGER'] },
  { path: '/billing', label: 'Billing', roles: ['CLIENT_MANAGER'] },
  { path: '/kpis', label: 'KPIs', roles: ['CLIENT_MANAGER'] },
  { path: '/users', label: 'Accounts', roles: ['ADMIN'] },
  { path: '/revenue', label: 'Revenue', roles: ['OPERATOR'] },
  { path: '/pricing', label: 'Pricing', roles: ['ADMIN'] },
]

/** Browser tab title for a path, from the same page names as the menu. */
export function pageTitle(path: string): string {
  const label = path === '/login' ? 'Log in' : PAGES.find(page => page.path === path)?.label
  return label ? `${label} | RayVolt` : 'RayVolt'
}

export function pagesFor(role: Role): Page[] {
  return PAGES.filter(page => page.roles.includes(role))
}

export function rolesFor(path: string): Role[] {
  return PAGES.find(page => page.path === path)?.roles ?? []
}

const HOME_BY_ROLE: Record<Role, string> = {
  USER: '/availability',
  OPERATOR: '/fleet',
  TECHNICIAN: '/technician/tickets',
  CLIENT_MANAGER: '/fleet',
  ADMIN: '/users',
}

/** Where a role lands after login. */
export function roleHome(role: Role): string {
  return HOME_BY_ROLE[role]
}

export function homePage(role: Role): Page | undefined {
  return PAGES.find(page => page.path === roleHome(role))
}
