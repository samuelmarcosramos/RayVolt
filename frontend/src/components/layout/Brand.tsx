import { useEffect, useRef } from 'react'
import { Link } from 'react-router-dom'
import Logo from '../reusable/Logo'
import { R_STEM, R_TOP, SCOOTER_DECK, SCOOTER_TOP, canMorph } from '../../utils/scooterShape'

const IDLE = 7000
const MORPH = 550
const RIDE = 1100

function Brand() {
  const markRef = useRef<HTMLSpanElement>(null)
  const wordRef = useRef<HTMLSpanElement>(null)
  const brushRef = useRef<HTMLSpanElement>(null)

  useEffect(() => {
    const mark = markRef.current
    const word = wordRef.current
    const brush = brushRef.current
    const top = mark?.querySelector<SVGPathElement>('.logo-top')
    const stem = mark?.querySelector<SVGPathElement>('.logo-stem')
    const wheels = Array.from(mark?.querySelectorAll<SVGCircleElement>('.logo-wheel') ?? [])
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false
    if (!mark || !word || !brush || !top || !stem || typeof mark.animate !== 'function' || reduced || !canMorph()) {
      return
    }
    let cancelled = false
    let timer: ReturnType<typeof setTimeout> | undefined
    const running: Animation[] = []

    const play = (element: Element, frames: Keyframe[], options: KeyframeAnimationOptions) => {
      const animation = element.animate(frames, { fill: 'both', ...options })
      running.push(animation)
      return animation.finished
    }

    const wait = (ms: number) => new Promise<void>((resolve) => {
      timer = setTimeout(resolve, ms)
    })

    const reset = () => {
      running.splice(0).forEach((animation) => animation.cancel())
    }

    const cycle = async () => {
      await wait(IDLE)
      if (cancelled) return

      const morph = { duration: MORPH, easing: 'cubic-bezier(0.65, 0, 0.35, 1)' }
      await Promise.all([
        play(top, [{ d: `path("${R_TOP}")` }, { d: `path("${SCOOTER_TOP}")` }], morph),
        play(stem, [{ d: `path("${R_STEM}")` }, { d: `path("${SCOOTER_DECK}")` }], morph),
        play(mark, [
          { transform: 'none' },
          { transform: 'scale(1.15, 0.85)', offset: 0.6 },
          { transform: 'scale(0.95, 1.08)', offset: 0.85 },
          { transform: 'none' },
        ], { duration: MORPH, easing: 'ease-in-out' }),
      ])
      if (cancelled) return

      await play(mark, [{ transform: 'none' }, { transform: 'translateX(-3px) rotate(-10deg)' }], {
        duration: 250,
        easing: 'cubic-bezier(0.2, 0.8, 0.2, 1)',
      })
      if (cancelled) return

      const markBox = mark.getBoundingClientRect()
      const wordBox = word.getBoundingClientRect()
      const travel = wordBox.right - markBox.left + 6
      const ride = { duration: RIDE, easing: 'cubic-bezier(0.45, 0, 0.55, 1)' }
      wheels.forEach((wheel) => play(wheel, [
        { transform: 'rotate(0turn)', strokeDasharray: '42 8.27' },
        { transform: 'rotate(5turn)', strokeDasharray: '42 8.27' },
      ], ride))
      const start = (markBox.width * 0.8) / travel
      await Promise.all([
        play(mark, [
          { transform: 'translateX(-3px) rotate(-10deg)' },
          { transform: 'translateX(0) rotate(0deg)', offset: 0.12 },
          { transform: `translateX(${travel - 6}px) rotate(0deg)`, offset: 0.85 },
          { transform: `translateX(${travel}px) rotate(0deg)`, opacity: 0 },
        ], ride),
        play(brush, [
          { clipPath: 'inset(0 100% 0 0)' },
          { clipPath: 'inset(0 100% 0 0)', offset: Math.min(start, 0.4) },
          { clipPath: 'inset(0 0 0 0)', offset: 0.85 },
          { clipPath: 'inset(0 0 0 0)' },
        ], ride),
      ])
      if (cancelled) return

      reset()
      play(brush, [{ clipPath: 'inset(0 0 0 0)', opacity: 1 }, { clipPath: 'inset(0 0 0 0)', opacity: 0 }], {
        duration: 900,
        easing: 'ease-out',
      })
      await play(mark, [
        { transform: 'scale(0)', opacity: 0 },
        { transform: 'scale(1.15)', opacity: 1, offset: 0.7 },
        { transform: 'scale(1)', opacity: 1 },
      ], { duration: 450, easing: 'cubic-bezier(0.34, 1.56, 0.64, 1)' })
      if (cancelled) return
      reset()
      void cycle()
    }

    void cycle()

    return () => {
      cancelled = true
      clearTimeout(timer)
      reset()
    }
  }, [])

  return (
    <Link className="brand" to="/" aria-label="RayVolt home">
      <span className="brand-mark" ref={markRef}>
        <Logo />
      </span>
      <span className="brand-word" ref={wordRef} aria-hidden="true">
        RayVolt
        <span className="brand-brush" ref={brushRef}>
          RayVolt
        </span>
      </span>
    </Link>
  )
}

export default Brand
