import { useEffect, useState } from 'react'
import TransitLineMap from '../components/TransitLineMap'
import { lineName, loadLines, loadPatterns, loadTrips, loadStopTimes, loadVehicles } from '../services/linesService'
import '../styles/LinesPage.css'

const clock = new Intl.DateTimeFormat('pt-PT', { timeZone: 'Europe/Lisbon', hour: '2-digit', minute: '2-digit' })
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
        if (!controller.signal.aborted) setResult({ id, date, error: error.message || 'Falha ao carregar os dados.' })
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

function fleetMessage(gps) {
  if (gps.loading) return 'A consultar as posições…'
  if (gps.error) return gps.error
  const fleet = gps.data
  if (fleet?.status === 'STALE') return 'Posições desatualizadas. A aguardar uma nova recolha.'
  if (fleet?.status !== 'AVAILABLE') return 'Posições indisponíveis para esta linha.'
  const [date, time] = fleet.simulatedAt.split('T')
  const count = fleet.vehicles.length
  const label = count === 0 ? 'Sem veículos em circulação na área coberta' : `Veículos em circulação: ${count}`
  return `${label} · Simulação de ${date.split('-').reverse().join('/')} às ${time.slice(0, 5)}`
}

export default function LinesPage() {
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

  return <div className="main-content lines-page">
    <h1>Linhas e horários</h1>
    <div className="line-filters">
      <Select label="Operador" value={agency} onChange={setAgency} disabled={!agencies.length}>
        <option value="">{catalogue.loading ? 'A carregar operadores…' : 'Seleciona um operador'}</option>
        {agencies.map((a) => <option key={a.gtfsId} value={a.gtfsId}>{a.name}</option>)}
      </Select>
      <Select label="Linha" value={line?.gtfsId || ''} onChange={setLineId} disabled={!line}>
        {!line && <option value="">Seleciona primeiro o operador</option>}
        {lines.map((l) => <option key={l.gtfsId} value={l.gtfsId}>{lineName(l)}</option>)}
      </Select>
      <Select label="Sentido" value={pattern?.code || ''} onChange={setPatternId} disabled={!pattern}>
        {!pattern && <option value="">{patterns.loading ? 'A carregar…' : 'Sem percurso selecionado'}</option>}
        {patterns.data?.map((p, index) => <option value={p.code} key={p.code}>
          {index + 1} · {p.stops[0]?.name} → {p.headsign || p.stops.at(-1)?.name || p.name}
        </option>)}
      </Select>
      <label className="line-field"><span>Data do serviço</span>
        <input type="date" value={date} onChange={(event) => setDate(event.target.value)} />
      </label>
    </div>
    {errors.map((error, i) => <p role="alert" key={i}>{error}</p>)}
    {catalogue.data?.length === 0 && <p>Sem linhas disponíveis no catálogo.</p>}
    {patterns.data?.length === 0 && <p>Sem percursos disponíveis para esta linha.</p>}
    {line && <div className="line-details">
      <section className="line-panel"><h2>Paragens e horários</h2>
        <Select label="Partida programada" value={trip?.id || ''} onChange={setTripId} disabled={!trip}>
          {!trip && <option value="">{trips.loading ? 'A consultar horários…' : 'Sem partida selecionada'}</option>}
          {trips.data?.map((t) => <option key={t.id} value={t.id}>
            {t.departure ? clock.format(new Date(t.departure)) : t.id}
          </option>)}
        </Select>
        {trips.data?.length === 0 && <p>Sem circulações neste sentido para a data escolhida.</p>}
        {times.loading && <p role="status">A carregar horários por paragem…</p>}
        {times.data?.length === 0 && <p>Horários por paragem indisponíveis.</p>}
        {stops?.length > 0 && <table><thead><tr><th>Paragem</th><th>Hora</th></tr></thead>
          <tbody>{stops.map(({ stop, scheduledArrival, scheduledDeparture }, index) => <tr key={index}>
            <th scope="row"><small>{index + 1}</small> {stop.name}</th>
            <td>{stopTime(index === stops.length - 1
              ? scheduledArrival ?? scheduledDeparture
              : scheduledDeparture ?? scheduledArrival)}</td>
          </tr>)}</tbody>
        </table>}
      </section>
      <section className="line-panel"><h2>Trajeto e veículos da linha</h2>
        <p role="status">{fleetMessage(gps)}</p>
        <TransitLineMap pattern={pattern} vehicles={gps.data?.vehicles} />
      </section>
    </div>}
  </div>
}
