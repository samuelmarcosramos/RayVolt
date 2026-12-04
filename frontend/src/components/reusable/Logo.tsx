import { R_STEM, R_TOP } from '../../utils/scooterShape'

type LogoProps = {
  className?: string
  wheels?: boolean
}

function Logo({ className = 'logo', wheels = true }: LogoProps) {
  return (
    <svg className={className} viewBox="0 0 100 100" aria-hidden="true">
      <g transform="translate(-2 -6)" fill="none" stroke="currentColor" strokeWidth="7" strokeLinecap="round">
        <path className="logo-top" d={R_TOP} strokeLinejoin="round" />
        <path className="logo-stem" d={R_STEM} />
        {wheels && (
          <>
            <circle className="logo-wheel" cx="28" cy="82" r="8" />
            <circle className="logo-wheel" cx="80" cy="82" r="8" />
          </>
        )}
      </g>
    </svg>
  )
}

export default Logo
