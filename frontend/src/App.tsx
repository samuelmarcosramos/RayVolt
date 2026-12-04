import { Navigate, Route, Routes } from 'react-router-dom'
import RequireAuth from './auth/RequireAuth'
import RequireRole from './auth/RequireRole'
import ScooterAvailabilityPage from './components/availability/ScooterAvailabilityPage'
import FleetPage from './components/fleet/FleetPage'
import HomePage from './components/home/HomePage'
import HubsPage from './components/hubs/HubsPage'
import Navbar from './components/layout/Navbar'
import LoginPage from './components/login/LoginPage'
import TechMetricsPage from './components/metrics/TechMetricsPage'
import UsersPage from './components/users/UsersPage'
import './App.css'

function App() {
  return (
    <div className="app">
      <Navbar />
      <main className="content">
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<RequireAuth />}>
            <Route path="/" element={<HomePage />} />
            <Route path="/availability" element={<ScooterAvailabilityPage />} />
            <Route path="/fleet" element={<FleetPage />} />
            <Route path="/hubs" element={<HubsPage />} />
            <Route path="/metrics" element={<TechMetricsPage />} />
            <Route path="/users" element={<RequireRole roles={['ADMIN']}><UsersPage /></RequireRole>} />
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
