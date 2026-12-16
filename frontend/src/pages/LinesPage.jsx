import { useEffect, useState } from 'react'
import TransitLineMap from '../components/TransitLineMap'
import { lineName, loadLines, loadPatterns, loadTrips, loadStopTimes, loadVehicles } from '../services/linesService'
import { useI18n } from '../i18n/I18nProvider'
import '../styles/LinesPage.css'

const today = () => new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Lisbon' }).format(new Date())

function stopTime(seconds) {
  if (!Number.isFinite(seconds)) return '—'
  const minutes = Math.floor(seconds / 60)
  const day = Math.floor(minutes / 1440)
  const hhmm = [Math.floor(minutes / 60) % 24, minutes % 60].map((n) => String(n).padStart(2, '0')).join(':')
  return day ? `${hhmm} (+${day} d)` : hhmm
}

function useTransportData(load, id, date = '', interval = 0) {
  const [result, setResult] = useState(null)
  useEffect(() => {
    if (!id) return
    const controller = new AbortController()
    let timer
    async function refresh() {
      try {
        const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(20000)])
        const data = await load(signal, id, date)
        if (!controller.signal.aborted) setResult({ id, date, data })
      } catch (error) {
        if (!controller.signal.aborted) setResult({ id, date, error: error.message || 'LOAD_ERROR' })
      }
      if (interval && !controller.signal.aborted) timer = setTimeout(refresh, interval)
    }
    refresh()
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [load, id, date, interval])
  return result?.id === id && result.date === date ? result : { loading: Boolean(id) }
}

function Select({ label, value, onChange, children, disabled }) {
  return <label className="line-field">
    <span>{label}</span>
    <select value={value} onChange={(event) => onChange(event.target.value)} disabled={disabled}>{children}</select>
  </label>
}

function fleetMessage(gps, t) {
  if (gps.loading) return t('lines.gps.loading')
  if (gps.error) return gps.error === 'LOAD_ERROR' ? t('lines.loadError') : gps.error
  const fleet = gps.data
  if (fleet?.status === 'STALE') return t('lines.gps.stale')
  if (fleet?.status !== 'AVAILABLE') return t('lines.gps.unavailable')
  const [date, time] = fleet.simulatedAt.split('T')
  const count = fleet.vehicles.length
  const label = count === 0 ? t('lines.gps.none') : t('lines.gps.count', { n: count })
  return `${label} · ${t('lines.gps.simulation', { date: date.split('-').reverse().join('/'), time: time.slice(0, 5) })}`
}

export default function LinesPage() {
  const { t, locale } = useI18n()
  const clock = new Intl.DateTimeFormat(locale, { timeZone: 'Europe/Lisbon', hour: '2-digit', minute: '2-digit' })
  const [agency, setAgency] = useState('')
  const [lineId, setLineId] = useState('')
  const [patternId, setPatternId] = useState('')
  const [date, setDate] = useState(today)
  const [tripId, setTripId] = useState('')
  const catalogue = useTransportData(loadLines, 'catalogue')
  const routes = catalogue.data || []
  const agencies = Array.from(new Map(routes.map((line) => [line.agency.gtfsId, line.agency])).values())
    .sort((a, b) => a.name.localeCompare(b.name, 'pt'))
  const lines = routes.filter((line) => line.agency.gtfsId === agency)
  const line = lines.find((item) => item.gtfsId === lineId) || lines[0]
  const patterns = useTransportData(loadPatterns, line?.gtfsId || '')
  const pattern = patterns.data?.find((item) => item.code === patternId) || patterns.data?.[0]
  const trips = useTransportData(loadTrips, (date && pattern?.code) || '', date)
  const trip = trips.data?.find((item) => item.id === tripId) || trips.data?.[0]
  const times = useTransportData(loadStopTimes, trip?.id || '')
  const gps = useTransportData(loadVehicles, line?.gtfsId || '', '', 5000)
  const stops = times.data?.length ? times.data : pattern?.stops.map((stop) => ({ stop }))
  const errors = [catalogue, patterns, trips, times].map((item) => item.error).filter(Boolean)
    .map((e) => (e === 'LOAD_ERROR' ? t('lines.loadError') : e))

  return <div className="main-content lines-page">
    <h1>{t('lines.title')}</h1>
    <div className="line-filters">
      <Select label={t('lines.operator')} value={agency} onChange={setAgency} disabled={!agencies.length}>
        <option value="">{catalogue.loading ? t('lines.loadingOperators') : t('lines.chooseOperator')}</option>
        {agencies.map((a) => <option key={a.gtfsId} value={a.gtfsId}>{a.name}</option>)}
      </Select>
      <Select label={t('lines.line')} value={line?.gtfsId || ''} onChange={setLineId} disabled={!line}>
        {!line && <option value="">{t('lines.chooseOperatorFirst')}</option>}
        {lines.map((l) => <option key={l.gtfsId} value={l.gtfsId}>{lineName(l)}</option>)}
      </Select>
      <Select label={t('lines.direction')} value={pattern?.code || ''} onChange={setPatternId} disabled={!pattern}>
        {!pattern && <option value="">{patterns.loading ? t('lines.loading') : t('lines.noPattern')}</option>}
        {patterns.data?.map((p, index) => <option value={p.code} key={p.code}>
          {index + 1} · {p.stops[0]?.name} → {p.headsign || p.stops.at(-1)?.name || p.name}
        </option>)}
      </Select>
      <label className="line-field"><span>{t('lines.date')}</span>
        <input type="date" value={date} onChange={(event) => setDate(event.target.value)} />
      </label>
    </div>
    {errors.map((error, i) => <p role="alert" key={i}>{error}</p>)}
    {catalogue.data?.length === 0 && <p>{t('lines.noLines')}</p>}
    {patterns.data?.length === 0 && <p>{t('lines.noPatterns')}</p>}
    {line && <div className="line-details">
      <section className="line-panel"><h2>{t('lines.stopsTitle')}</h2>
        <Select label={t('lines.departure')} value={trip?.id || ''} onChange={setTripId} disabled={!trip}>
          {!trip && <option value="">{trips.loading ? t('lines.loadingTimes') : t('lines.noDeparture')}</option>}
          {trips.data?.map((tr) => <option key={tr.id} value={tr.id}>
            {tr.departure ? clock.format(new Date(tr.departure)) : tr.id}
          </option>)}
        </Select>
        {trips.data?.length === 0 && <p>{t('lines.noTrips')}</p>}
        {times.loading && <p role="status">{t('lines.loadingStopTimes')}</p>}
        {times.data?.length === 0 && <p>{t('lines.noStopTimes')}</p>}
        {stops?.length > 0 && <table><thead><tr><th>{t('lines.stop')}</th><th>{t('lines.time')}</th></tr></thead>
          <tbody>{stops.map(({ stop, scheduledArrival, scheduledDeparture }, index) => <tr key={index}>
            <th scope="row"><small>{index + 1}</small> {stop.name}</th>
            <td>{stopTime(index === stops.length - 1
              ? scheduledArrival ?? scheduledDeparture
              : scheduledDeparture ?? scheduledArrival)}</td>
          </tr>)}</tbody>
        </table>}
      </section>
      <section className="line-panel"><h2>{t('lines.mapTitle')}</h2>
        <p role="status">{fleetMessage(gps, t)}</p>
        <TransitLineMap pattern={pattern} vehicles={gps.data?.vehicles} />
      </section>
    </div>}
  </div>
}
