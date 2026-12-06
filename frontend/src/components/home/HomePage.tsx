import { useCallback, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { homePage } from '../../auth/access'
import { useAuth } from '../../auth/useAuth'
import HomeIntro from './HomeIntro'
import './Home.css'

function HomePage() {
  const { user } = useAuth()
  const start = user ? homePage(user.role) : undefined
  const [intro, setIntro] = useState(true)
  const pageRef = useRef<HTMLElement>(null)
  const endIntro = useCallback(() => setIntro(false), [])

  return (
    <>
      <section
        ref={pageRef}
        className={intro ? 'welcome welcome--intro' : 'welcome'}
        aria-labelledby="welcome-title"
      >
        <p className="eyebrow">Move your workplace forward</p>
        <h1 id="welcome-title" className="hero-title">
          <span className="hero-first">Your site,</span>{' '}
          <span className="hero-motion">in motion.</span>
        </h1>
        <p className="intro">
          Shared e-scooters for the people who keep Valdren Works moving.
          Find a ride, get where you need to be, and leave the fleet to us.
        </p>
        {start && (
          <Link className="button" to={start.path}>
            {start.label}
          </Link>
        )}
      </section>
      {intro && <HomeIntro page={pageRef} onDone={endIntro} />}
    </>
  )
}

export default HomePage
