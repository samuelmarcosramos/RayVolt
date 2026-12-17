import { useEffect } from 'react'
import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { pageTitle, rolesFor } from './auth/access'
import RequireAuth from './auth/RequireAuth'
import RequireRole from './auth/RequireRole'
import ScooterAvailabilityPage from './components/availability/ScooterAvailabilityPage'
import FleetPage from './components/fleet/FleetPage'
import HomePage from './components/home/HomePage'
import HubsPage from './components/hubs/HubsPage'
import Navbar from './components/layout/Navbar'
import TechnicianTicketsPage from './components/technician-tickets/TechnicianTicketsPage'
import LoginPage from './components/login/LoginPage'
import TechMetricsPage from './components/metrics/TechMetricsPage'
import UsersPage from './components/users/UsersPage'
import TripsPage from './components/trips/TripsPage'
import RulesPage from './components/rules/RulesPage'
import WalletPage from './components/wallet/WalletPage'
import BusinessKpisPage from './components/kpis/BusinessKpisPage'
import BillingPage from './components/billing/BillingPage'
import RevenuePage from './components/revenue/RevenuePage'
import PricingPage from './components/pricing/PricingPage'
import './App.css'

function App() {
  const { pathname } = useLocation()
  useEffect(() => { document.title = pageTitle(pathname) }, [pathname])
  return (
    <div className="app">
      <Navbar />
      <main className="content">
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<RequireAuth />}>
            <Route path="/" element={<HomePage />} />
            <Route path="/availability" element={<RequireRole roles={rolesFor('/availability')}><ScooterAvailabilityPage /></RequireRole>} />
            <Route path="/trips" element={<RequireRole roles={rolesFor('/trips')}><TripsPage /></RequireRole>} />
            <Route path="/wallet" element={<RequireRole roles={rolesFor('/wallet')}><WalletPage /></RequireRole>} />
            <Route path="/fleet" element={<RequireRole roles={rolesFor('/fleet')}><FleetPage /></RequireRole>} />
            <Route path="/technician/tickets" element={<RequireRole roles={rolesFor('/technician/tickets')}><TechnicianTicketsPage /></RequireRole>} />
            <Route path="/hubs" element={<RequireRole roles={rolesFor('/hubs')}><HubsPage /></RequireRole>} />
            <Route path="/metrics" element={<RequireRole roles={rolesFor('/metrics')}><TechMetricsPage /></RequireRole>} />
            <Route path="/billing" element={<RequireRole roles={rolesFor('/billing')}><BillingPage /></RequireRole>} />
            <Route path="/revenue" element={<RequireRole roles={rolesFor('/revenue')}><RevenuePage /></RequireRole>} />
            <Route path="/pricing" element={<RequireRole roles={rolesFor('/pricing')}><PricingPage /></RequireRole>} />
            <Route path="/rules" element={<RequireRole roles={rolesFor('/rules')}><RulesPage /></RequireRole>} />
            <Route path="/kpis" element={<RequireRole roles={rolesFor('/kpis')}><BusinessKpisPage /></RequireRole>} />
            <Route path="/users" element={<RequireRole roles={rolesFor('/users')}><UsersPage /></RequireRole>} />
          </Route>
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
      <footer className="footer">
        <span>RayVolt</span>
        <span>Reliable rides. Ready when you are.</span>
      </footer>
    </div>
  )
}

export default App
