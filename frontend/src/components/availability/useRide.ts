import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError } from '../../api/http'
import * as api from '../../api/rideService'

const ACTIVE_REFRESH_MS = 15000
const UNLOCK_REFRESH_MS = 3000

type Confirmation = { kind: 'start'; scooterId: number } | { kind: 'end' } | null

export function useRide() {
  const [booking, setBooking] = useState<api.Booking | null>(null)
  const [trip, setTrip] = useState<api.Trip | null>(null)
  const [summary, setSummary] = useState<api.Trip | null>(null)
  const [terms, setTerms] = useState<api.RideTerms | null>(null)
  const [session, setSession] = useState<'loading' | 'ready' | 'signed-out' | 'unavailable'>('loading')
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [confirmation, setConfirmation] = useState<Confirmation>(null)
  const [revision, setRevision] = useState(0)
  const request = useRef<AbortController | null>(null)
  const generation = useRef(0)
  const busyRef = useRef(false)
  const loadFailed = useRef(false)
  const cachedTerms = useRef<api.RideTerms | null>(null)

  const refresh = useCallback((includeTerms = true, skipIfPending = false) => {
    if (busyRef.current || (skipIfPending && request.current)) return Promise.resolve(undefined)
    request.current?.abort()
    const controller = new AbortController()
    request.current = controller
    const version = ++generation.current
    return Promise.all([
      api.getCurrentBooking(controller.signal), api.getCurrentTrip(controller.signal),
      includeTerms || !cachedTerms.current ? api.getRideTerms(controller.signal) : Promise.resolve(cachedTerms.current),
    ]).then(([currentBooking, currentTrip, currentTerms]) => {
      if (controller.signal.aborted || version !== generation.current) return
      cachedTerms.current = currentTerms
      setBooking(currentBooking); setTrip(currentTrip); setTerms(currentTerms); setSession('ready')
      if (loadFailed.current) { loadFailed.current = false; setError(''); setRevision(v => v + 1) }
      return currentTerms
    }).catch((failure: unknown) => {
      if (controller.signal.aborted || version !== generation.current) return
      setConfirmation(null)
      if (failure instanceof ApiError && failure.status === 401) {
        cachedTerms.current = null
        setSession('signed-out'); setTrip(null); setBooking(null); setSummary(null)
      } else {
        loadFailed.current = true; setSession('unavailable'); setError(failure instanceof Error ? failure.message : 'Could not load your ride.')
      }
    }).finally(() => {
      if (request.current === controller) request.current = null
    })
  }, [])

  useEffect(() => {
    void refresh()
    const resume = () => { if (document.visibilityState === 'visible' && navigator.onLine) void refresh() }
    const visibility = () => {
      if (document.visibilityState === 'hidden') request.current?.abort()
      else resume()
    }
    const offline = () => {
      request.current?.abort()
      loadFailed.current = true
      setConfirmation(null); setSession('unavailable')
      setError('Connection lost. Your ride will be checked when you reconnect.')
    }
    window.addEventListener('focus', resume)
    window.addEventListener('online', resume)
    window.addEventListener('offline', offline)
    document.addEventListener('visibilitychange', visibility)
    return () => {
      request.current?.abort()
      window.removeEventListener('focus', resume)
      window.removeEventListener('online', resume)
      window.removeEventListener('offline', offline)
      document.removeEventListener('visibilitychange', visibility)
    }
  }, [refresh])

  const hasActiveRide = !!booking || !!trip
  const refreshDelay = trip && !trip.unlockConfirmed ? UNLOCK_REFRESH_MS : ACTIVE_REFRESH_MS
  useEffect(() => {
    if (!hasActiveRide) return
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible' && navigator.onLine) void refresh(false, true)
    }, refreshDelay)
    return () => window.clearInterval(timer)
  }, [hasActiveRide, refreshDelay, refresh])

  async function act(kind: string, operation: () => Promise<void>) {
    if (busyRef.current || session !== 'ready') return
    busyRef.current = true; request.current?.abort(); generation.current++
    setBusy(kind); setError(''); setMessage('')
    try { await operation() }
    catch (failure) {
      setError(failure instanceof Error ? failure.message : 'The action could not be completed.')
      if (failure instanceof ApiError && failure.status === 401) {
        setSession('signed-out'); setTrip(null); setBooking(null); setSummary(null)
      }
    } finally {
      busyRef.current = false; setBusy(''); setConfirmation(null); setRevision(v => v + 1)
      void refresh()
    }
  }

  const book = (id: number) => act('book', async () => {
    setBooking(await api.bookScooter(id)); setSummary(null); setMessage('Scooter booked. You have ten minutes to start.')
  })
  const cancel = () => act('cancel', async () => {
    if (!booking) return
    await api.cancelBooking(booking.scooterId); setBooking(null); setMessage('Booking cancelled at no cost.')
  })
  const start = (id: number) => act('start', async () => {
    setTrip(await api.startTrip(id)); setBooking(null); setSummary(null); setMessage('Trip started.')
  })
  const end = (damageDescription?: string) => act('end', async () => {
    if (!trip) return
    let completed: api.Trip
    try { completed = await api.endTrip(trip.id, damageDescription) }
    catch (failure) {
      // A lost response must never cause a second end or a misleading empty state.
      if (!(failure instanceof ApiError)) {
        const saved = await api.getTrip(trip.id)
        if (!saved.endedAt) throw failure
        completed = saved
      } else throw failure
    }
    setSummary(completed); setTrip(null)
    setMessage(damageDescription === undefined ? 'Trip ended.' : 'Trip ended. Damage reported, the scooter goes to repair.')
  })
  const requestStart = async (id: number) => {
    const currentTerms = await refresh()
    if (!currentTerms) return
    if (currentTerms.depositRequired) setConfirmation({ kind: 'start', scooterId: id })
    else void start(id)
  }
  const confirm = (damageDescription?: string) => {
    if (confirmation?.kind === 'start') void start(confirmation.scooterId)
    if (confirmation?.kind === 'end') void end(damageDescription)
  }
  const bookingExpired = useCallback(() => {
    setMessage('Your booking time has elapsed. Checking availability…')
    setRevision(v => v + 1)
    if (document.visibilityState === 'visible' && navigator.onLine) void refresh(false)
  }, [refresh])

  return { booking, trip, summary, terms, session, busy, error, message, revision, confirmation,
    book, cancel, requestStart, confirm, bookingExpired,
    requestEnd: () => setConfirmation({ kind: 'end' }),
    closeConfirmation: () => { if (!busyRef.current) setConfirmation(null) },
  }
}
export type RideState = ReturnType<typeof useRide>
