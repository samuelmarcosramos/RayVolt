import { useEffect, useRef, useState } from 'react'
import ActionButton from '../reusable/ActionButton'
import Dialog from '../reusable/Dialog'
import { DAMAGE_DESCRIPTION_MAX } from '../../api/rideService'
import type { RideState } from './useRide'
import './RidePanel.css'

const currency = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'EUR' })
const money = (amount: number | null | undefined) => currency.format(amount ?? 0)
function duration(seconds: number) {
  const value = Math.max(0, Math.floor(seconds))
  return `${Math.floor(value / 60)} min ${value % 60} s`
}

export default function RidePanel({ ride, startBlocked = false }: { ride: RideState; startBlocked?: boolean }) {
  const { booking, bookingExpired } = ride
  const [now, setNow] = useState(Date.now)
  const expired = useRef('')
  const summary = useRef<HTMLHeadingElement>(null)
  const tripHeading = useRef<HTMLHeadingElement>(null)
  const bookingHeading = useRef<HTMLHeadingElement>(null)
  const feedback = useRef<HTMLDivElement>(null)
  const [reportDamage, setReportDamage] = useState(false)
  const [damage, setDamage] = useState('')
  const [damageTripId, setDamageTripId] = useState(ride.trip?.id)
  if (ride.trip?.id !== damageTripId) {
    setDamageTripId(ride.trip?.id); setReportDamage(false); setDamage('')
  }
  const closeDialog = () => { setReportDamage(false); setDamage(''); ride.closeConfirmation() }
  const damageMissing = reportDamage && damage.trim() === ''
  const remaining = ride.booking ? Math.max(0, Math.ceil((Date.parse(ride.booking.expiresAt) - now) / 1000)) : 0

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [])
  useEffect(() => {
    if (booking && remaining === 0 && expired.current !== booking.expiresAt) {
      expired.current = booking.expiresAt; bookingExpired()
    }
  }, [remaining, booking, bookingExpired])
  useEffect(() => {
    if (!ride.summary) return
    const timer = window.setTimeout(() => summary.current?.focus(), 0)
    return () => window.clearTimeout(timer)
  }, [ride.summary])

  useEffect(() => {
    if (!ride.trip?.id) return
    const timer = window.setTimeout(() => tripHeading.current?.focus(), 0)
    return () => window.clearTimeout(timer)
  }, [ride.trip?.id])
  useEffect(() => {
    if (!ride.booking?.scooterId) return
    const timer = window.setTimeout(() => bookingHeading.current?.focus(), 0)
    return () => window.clearTimeout(timer)
  }, [ride.booking?.scooterId])
  useEffect(() => {
    if (ride.error || ride.message === 'Booking cancelled at no cost.') feedback.current?.focus()
  }, [ride.error, ride.message])

  const elapsed = ride.trip ? (now - Date.parse(ride.trip.startedAt)) / 1000 : 0
  return <div className="ride-status">
    {!ride.trip && ride.terms && ride.session === 'ready' && <div className="ride-terms">
      <p>Trips up to {ride.terms.maxMinutes} minutes, plus {ride.terms.graceMinutes} minutes of grace. Overtime: {money(ride.terms.overtimeRate)} per extra minute. Outside a hub: {money(ride.terms.noHubFee)}.</p>
      {ride.terms.depositRequired && <p>A {money(ride.terms.depositAmount)} deposit is held when you start. It is returned at a correct end; applicable charges are taken from it and the rest is returned.</p>}
    </div>}
    <div className="ride-feedback" ref={feedback} tabIndex={-1}>
      {ride.error && <p role="alert" className="availability-error">{ride.error}</p>}
      {!ride.error && ride.message && <p role="status">{ride.message}</p>}
      {ride.session === 'loading' && <p role="status">Loading your ride…</p>}
      {ride.session === 'signed-out' && <p role="status">Sign in to book or start a ride.</p>}
    </div>
    {ride.booking && <section className="ride-card" aria-labelledby="booking-title">
      <div className="ride-card-heading"><div><h2 id="booking-title" ref={bookingHeading} tabIndex={-1}>Your booking</h2><p>Scooter #{ride.booking.scooterId}</p></div>
        <div className="ride-clock"><span>Time left</span><strong aria-label="Time left on booking">{Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, '0')}</strong></div></div>
      <div className="ride-actions">
        <ActionButton disabled={ride.session !== 'ready' || !!ride.busy || remaining === 0} onClick={() => { void ride.cancel() }} pending={ride.busy === 'cancel'}>Cancel booking</ActionButton>
        <ActionButton emphasis="primary" disabled={ride.session !== 'ready' || !!ride.busy || remaining === 0} onClick={() => ride.requestStart(ride.booking!.scooterId)} pending={ride.busy === 'start'}>Start booked scooter</ActionButton>
      </div>
    </section>}
    {ride.trip && <section className="ride-card" aria-labelledby="trip-title">
      <div className="ride-card-heading"><div><h2 id="trip-title" ref={tripHeading} tabIndex={-1}>Your trip</h2><p>Scooter #{ride.trip.scooterId}</p></div><div className="ride-clock"><span>Elapsed time</span><strong>{duration(elapsed)}</strong></div></div>
      {!ride.trip.unlockConfirmed && <p role="status">Waiting for the scooter to confirm the unlock…</p>}
      <ActionButton emphasis="primary" disabled={ride.session !== 'ready' || !!ride.busy || !ride.trip.unlockConfirmed || remaining === 0 || startBlocked} onClick={ride.requestEnd} pending={ride.busy === 'end'}>End trip</ActionButton>
    </section>}
    {ride.summary && <section className="ride-card" aria-labelledby="trip-summary-title">
      <h2 id="trip-summary-title" ref={summary} tabIndex={-1}>Trip complete</h2>
      <p>Scooter #{ride.summary.scooterId}</p>
      <dl className="ride-summary">
        <div><dt>Trip time</dt><dd>{duration((Date.parse(ride.summary.endedAt!) - Date.parse(ride.summary.startedAt)) / 1000)}</dd></div>
        <div><dt>Distance</dt><dd>{ride.summary.kmRidden!.toFixed(2)} km</dd></div>
        <div><dt>Overtime ({ride.summary.overtimeMinutes} min)</dt><dd>{money(ride.summary.overtimeCharge)}</dd></div>
        <div><dt>Outside-hub charge</dt><dd>{money(ride.summary.noHubCharge)}</dd></div>
        <div className="ride-total"><dt>Total charges</dt><dd>{money(ride.summary.totalCharge)}</dd></div>
        {ride.summary.depositSettlement && <>
          <div><dt>Deposit held</dt><dd>{money(ride.summary.depositSettlement.heldAmount)}</dd></div>
          <div><dt>Taken from deposit</dt><dd>{money(ride.summary.depositSettlement.capturedAmount)}</dd></div>
          <div><dt>Deposit returned</dt><dd>{money(ride.summary.depositSettlement.releasedAmount)}</dd></div>
          {ride.summary.totalCharge > ride.summary.depositSettlement.capturedAmount && <div>
            <dt>Charges above deposit</dt><dd>{money(ride.summary.totalCharge - ride.summary.depositSettlement.capturedAmount)}</dd>
          </div>}
        </>}
      </dl>
    </section>}
    <Dialog open={!!ride.confirmation} busy={!!ride.busy} onClose={closeDialog}
      title={ride.confirmation?.kind === 'start' ? 'Start this trip?' : 'End this trip?'}>
      <p>{ride.confirmation?.kind === 'start'
        ? `A ${money(ride.terms?.depositAmount)} deposit will be held. At a correct end it will be returned in full. Applicable charges are taken from the deposit and the rest is returned.`
        : 'The trip time, distance and applicable charges will be saved. If you report damage, the deposit stays on hold until a technician decides. Otherwise, any held deposit is used toward the charges and the rest is returned.'}</p>
      {ride.confirmation?.kind === 'end' && <div className="ride-damage">
        <label className="ride-damage-toggle">
          <input type="checkbox" checked={reportDamage} disabled={!!ride.busy} onChange={event => setReportDamage(event.target.checked)} />
          Report damage
        </label>
        {reportDamage && <>
          <label htmlFor="ride-damage-description">What happened?</label>
          <textarea id="ride-damage-description" required maxLength={DAMAGE_DESCRIPTION_MAX} rows={4} value={damage}
            disabled={!!ride.busy} onChange={event => setDamage(event.target.value)} />
          <p className="ride-damage-hint">{damage.length}/{DAMAGE_DESCRIPTION_MAX} characters. A technician checks the scooter before any damage charge.</p>
        </>}
      </div>}
      <div className="dialog-actions">
        <button data-autofocus className="action-button" type="button" disabled={!!ride.busy} onClick={closeDialog}>{ride.confirmation?.kind === 'start' ? 'Keep choosing' : 'Keep riding'}</button>
        <ActionButton emphasis="primary" pending={!!ride.busy} disabled={damageMissing}
          onClick={() => ride.confirm(reportDamage ? damage : undefined)}>{ride.confirmation?.kind === 'start' ? 'Start trip' : 'End trip'}</ActionButton>
      </div>
    </Dialog>
  </div>
}
