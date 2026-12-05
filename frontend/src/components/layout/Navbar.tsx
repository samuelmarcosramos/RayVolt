import { useState } from 'react'
import { NavLink, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/useAuth'
import Brand from './Brand'
import './Navbar.css'

type Theme = 'dark' | 'light'

function currentTheme(): Theme {
  return document.documentElement.dataset.theme === 'light' ? 'light' : 'dark'
}

function remember(theme: Theme): boolean {
  try {
    localStorage.setItem('theme', theme)
    return true
  } catch {
    return false
  }
}

function Navbar() {
  const [theme, setTheme] = useState<Theme>(currentTheme)
  const { user, logout } = useAuth()
  const navigate = useNavigate()
  const nextTheme: Theme = theme === 'dark' ? 'light' : 'dark'

  const toggleTheme = () => {
    document.documentElement.dataset.theme = nextTheme
    remember(nextTheme)
    setTheme(nextTheme)
  }

  const logOut = () => {
    logout()
    navigate('/login', { replace: true })
  }

  return (
    <header className="navbar">
      <Brand />
      {user && (
        <nav aria-label="Main">
          <ul className="nav-links">
            <li>
              <NavLink to="/" end>
                Home
              </NavLink>
            </li>
            <li>
              <NavLink to="/availability">Find a scooter</NavLink>
            </li>
            <li>
              <NavLink to="/fleet">Fleet</NavLink>
            </li>
            <li>
              <NavLink to="/hubs">Hubs</NavLink>
            </li>
            <li>
              <NavLink to="/metrics">Metrics</NavLink>
            </li>
            {user.role === 'ADMIN' && (
              <li>
                <NavLink to="/users">Accounts</NavLink>
              </li>
            )}
          </ul>
        </nav>
      )}
      {user && (
        <div className="session">
          <span className="session-user">{user.name}</span>
          <button type="button" className="logout" onClick={logOut}>
            Log out
          </button>
        </div>
      )}
      <button type="button" className="theme-toggle" aria-label={`Switch to ${nextTheme} theme`} onClick={toggleTheme}>
        {theme === 'dark' ? (
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <circle cx="12" cy="12" r="4.5" />
            <path d="M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4" />
          </svg>
        ) : (
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5Z" />
          </svg>
        )}
      </button>
    </header>
  )
}

export default Navbar
