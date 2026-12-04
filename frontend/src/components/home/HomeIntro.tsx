import { type RefObject, useLayoutEffect, useRef } from 'react'
import { R_STEM, R_TOP, SCOOTER_DECK, SCOOTER_TOP, canMorph } from '../../utils/scooterShape'

type HomeIntroProps = {
  page: RefObject<HTMLElement | null>
  onDone: () => void
}

const SIZE = 180

const EASE_OUT = 'cubic-bezier(0.2, 0.8, 0.2, 1)'
const EASE_IN = 'cubic-bezier(0.55, 0, 0.9, 0.4)'
const EASE_BACK = 'cubic-bezier(0.34, 1.56, 0.64, 1)'

function HomeIntro({ page, onDone }: HomeIntroProps) {
  const stageRef = useRef<HTMLDivElement>(null)
  const riderRef = useRef<HTMLDivElement>(null)
  const topRef = useRef<SVGPathElement>(null)
  const stemRef = useRef<SVGPathElement>(null)
  const wheelRefs = useRef<(SVGGElement | null)[]>([])
  const lineRefs = useRef<(HTMLSpanElement | null)[]>([])
  const puffRefs = useRef<(HTMLSpanElement | null)[]>([])

  useLayoutEffect(() => {
    const stage = stageRef.current
    const rider = riderRef.current
    const top = topRef.current
    const stem = stemRef.current
    const content = page.current
    const wheels = wheelRefs.current
    const lines = lineRefs.current
    const puffs = puffRefs.current
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false
    if (!stage || !rider || !top || !stem || !content || typeof stage.animate !== 'function' || reduced) {
      onDone()
      return
    }
    const running: Animation[] = []
    let cancelled = false

    const play = (element: Element, frames: Keyframe[], options: KeyframeAnimationOptions) => {
      const animation = element.animate(frames, { fill: 'both', ...options })
      running.push(animation)
      return animation.finished
    }

    const spin = (duration: number, turns: number, easing: string) =>
      Promise.all(wheels.map((wheel) => wheel && play(wheel, [
        { transform: 'rotate(0turn)' },
        { transform: `rotate(${turns}turn)` },
      ], { duration, easing, fill: 'none' })))

    const ride = 1000
    const pullDelay = 120
    const travel = window.innerWidth / 2 + SIZE * 1.5

    play(content, [
      { transform: 'translateX(-100vw) skewX(-12deg)', opacity: 0 },
      { opacity: 1, offset: 0.25 },
      { transform: 'translateX(3vw) skewX(4deg)', offset: 0.75 },
      { transform: 'translateX(-0.5vw) skewX(-1deg)', offset: 0.9 },
      { transform: 'none', opacity: 1 },
    ], { duration: 1100, delay: 99999, easing: EASE_OUT })
    const contentHold = running[running.length - 1]

    const run = async () => {
      await play(stage, [
        { opacity: 0, transform: 'scale(0.5) rotate(-12deg)' },
        { opacity: 1, transform: 'scale(1) rotate(0deg)' },
      ], { duration: 600, easing: EASE_BACK })
      await new Promise((resolve) => setTimeout(resolve, 250))
      if (cancelled) return

      if (canMorph()) {
        const morph = { duration: 750, easing: 'cubic-bezier(0.65, 0, 0.35, 1)' }
        await Promise.all([
          play(top, [{ d: `path("${R_TOP}")` }, { d: `path("${SCOOTER_TOP}")` }], morph),
          play(stem, [{ d: `path("${R_STEM}")` }, { d: `path("${SCOOTER_DECK}")` }], morph),
          play(rider, [
            { transform: 'scale(1, 1)' },
            { transform: 'scale(1.08, 0.9)', offset: 0.6 },
            { transform: 'scale(0.96, 1.05)', offset: 0.85 },
            { transform: 'scale(1, 1)' },
          ], { duration: 750, easing: 'ease-in-out' }),
        ])
      } else {
        await play(rider, [{ opacity: 1 }, { opacity: 0.4 }, { opacity: 1 }], { duration: 500 })
        top.setAttribute('d', SCOOTER_TOP)
        stem.setAttribute('d', SCOOTER_DECK)
      }
      if (cancelled) return

      await Promise.all([
        play(rider, [
          { transform: 'translateX(0) rotate(0deg)' },
          { transform: 'translateX(-24px) rotate(-7deg)' },
        ], { duration: 380, easing: EASE_OUT }),
        spin(380, -0.4, EASE_OUT),
        ...lines.map((line, index) => line && play(line, [
          { opacity: 0, transform: 'scaleX(0.2)' },
          { opacity: 0.8, transform: 'scaleX(1)' },
        ], { duration: 300, delay: index * 50, easing: EASE_OUT })),
      ])
      if (cancelled) return

      puffs.forEach((puff, index) => puff && play(puff, [
        { opacity: 0.7, transform: 'translate(0, 0) scale(0.4)' },
        { opacity: 0, transform: `translate(${-40 - index * 25}px, ${-10 - index * 8}px) scale(1.6)` },
      ], { duration: 650, delay: index * 60, easing: EASE_OUT }))

      contentHold.cancel()
      const pull = play(content, [
        { transform: 'translateX(-100vw) skewX(-12deg)', opacity: 0 },
        { opacity: 1, offset: 0.25 },
        { transform: 'translateX(3vw) skewX(4deg)', offset: 0.75 },
        { transform: 'translateX(-0.5vw) skewX(-1deg)', offset: 0.9 },
        { transform: 'none', opacity: 1 },
      ], { duration: 1100, delay: pullDelay, easing: EASE_OUT })

      await Promise.all([
        play(rider, [
          { transform: 'translateX(-24px) rotate(-7deg)' },
          { transform: 'translateX(0) rotate(0deg)', offset: 0.2 },
          { transform: `translateX(${travel}px) rotate(2deg)` },
        ], { duration: ride, easing: EASE_IN }),
        spin(ride, 6, EASE_IN),
        ...lines.map((line, index) => line && play(line, [
          { opacity: 0.8, transform: 'translateX(0) scaleX(1)' },
          { opacity: 0, transform: 'translateX(-30px) scaleX(2.6)' },
        ], { duration: ride, delay: index * 40, easing: EASE_IN })),
        pull,
      ])
    }

    run()
      .then(() => {
        if (!cancelled) onDone()
      })
      .catch(() => {})

    return () => {
      cancelled = true
      running.forEach((animation) => animation.cancel())
    }
  }, [page, onDone])

  return (
    <div className="home-intro" aria-hidden="true">
      <div className="home-intro-stage" ref={stageRef} style={{ width: SIZE, height: SIZE }}>
        <div className="home-intro-rider" ref={riderRef}>
          {[0, 1, 2].map((index) => (
            <span
              key={`line-${index}`}
              className="home-intro-line"
              ref={(element) => {
                lineRefs.current[index] = element
              }}
              style={{ top: `${44 + index * 12}%`, width: `${40 - index * 10}%` }}
            />
          ))}
          {[0, 1, 2].map((index) => (
            <span
              key={`puff-${index}`}
              className="home-intro-puff"
              ref={(element) => {
                puffRefs.current[index] = element
              }}
            />
          ))}
          <svg className="home-intro-scooter" viewBox="0 0 100 100">
            <g transform="translate(-2 -6)" fill="none" stroke="currentColor" strokeWidth="7" strokeLinecap="round" strokeLinejoin="round">
              <path ref={topRef} d={R_TOP} />
              <path ref={stemRef} d={R_STEM} />
              {[28, 80].map((x, index) => (
                <g
                  key={x}
                  className="home-intro-wheel"
                  ref={(element) => {
                    wheelRefs.current[index] = element
                  }}
                >
                  <circle cx={x} cy="82" r="8" />
                  <path d={`M${x - 4} 82 L${x + 4} 82`} strokeWidth="3" />
                </g>
              ))}
            </g>
          </svg>
        </div>
      </div>
    </div>
  )
}

export default HomeIntro
