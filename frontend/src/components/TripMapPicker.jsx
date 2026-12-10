import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { importLibrary, setOptions } from '@googlemaps/js-api-loader'
import '../styles/TripMapPicker.css'
import { knownCoordinates } from '../services/routeService'

const apiKey = import.meta.env.VITE_GOOGLE_MAPS_API_KEY?.trim()
if (apiKey) setOptions({ key: apiKey, language: 'pt-PT', region: 'PT', v: 'quarterly' })

const fields = [
  { key: 'origin', label: 'Origem', letter: 'A', color: '#087443' },
  { key: 'destination', label: 'Destino', letter: 'B', color: '#172b45' },
]

function formatPoint({ lat, lng }) {
  return `${lat.toFixed(6)}, ${lng.toFixed(6)}`
}

export default function TripMapPicker({ origin, destination, onApply, onClose }) {
  const dialog = useRef(null)
  const container = useRef(null)
  const updateMarkers = useRef(null)
  const [loadedMap, setLoadedMap] = useState(null)
  const [draft, setDraft] = useState({ origin, destination })
  const [active, setActive] = useState('origin')
  const [error, setError] = useState(apiKey ? '' : 'Para abrir o mapa, configura VITE_GOOGLE_MAPS_API_KEY no frontend.')

  const pick = useEffectEvent((position) => {
    const value = formatPoint(position.toJSON())
    setDraft((current) => ({ ...current, [active]: value }))
    if (active === 'origin') setActive('destination')
  })

  useEffect(() => {
    const modal = dialog.current
    modal.showModal()
    if (!apiKey) return () => modal.close()
    let closed = false
    let listener
    let pins = []
    async function openMap() {
      const [{ Map }, { AdvancedMarkerElement, PinElement }, { LatLngBounds }] = await Promise.all([
        importLibrary('maps'), importLibrary('marker'), importLibrary('core'),
      ])
      if (closed) return
      const points = [origin, destination].map(knownCoordinates).filter(Boolean)
        .map(({ lat, lon }) => ({ lat, lng: lon }))
      const map = new Map(container.current, {
        mapId: import.meta.env.VITE_GOOGLE_MAPS_MAP_ID || 'DEMO_MAP_ID',
        center: points[0] || { lat: 41.55, lng: -8.55 },
        zoom: points.length ? 14 : 9,
        clickableIcons: false,
        streetViewControl: false,
        fullscreenControl: false,
        zoomControl: true,
        draggableCursor: 'crosshair',
      })
      if (points.length === 2) {
        const bounds = new LatLngBounds(points[0], points[0])
        if (!bounds.contains(points[1])) map.fitBounds(bounds.extend(points[1]), 42)
      }
      listener = map.addListener('click', ({ latLng }) => { if (latLng) pick(latLng) })
      pins = fields.map(({ key, label, letter, color }) => {
        const marker = new AdvancedMarkerElement({
          map,
          title: `${label} · Arrasta o pino para ajustar`,
          gmpDraggable: true,
        })
        marker.append(new PinElement({
          background: color,
          borderColor: '#ffffff',
          glyphColor: '#ffffff',
          glyphText: letter,
        }))
        function savePosition() {
          const value = formatPoint(marker.position)
          setDraft((current) => ({ ...current, [key]: value }))
        }
        marker.addEventListener('gmp-dragend', savePosition)
        return { key, marker, savePosition }
      })
      updateMarkers.current = (places) => {
        for (const { key, marker } of pins) {
          const point = knownCoordinates(places[key])
          marker.position = point ? { lat: point.lat, lng: point.lon } : null
        }
      }
      setLoadedMap(map)
    }
    openMap().catch(() => {
      if (!closed) setError('Não foi possível carregar o Google Maps. Verifica a ligação e a configuração da chave.')
    })
    return () => {
      closed = true
      listener?.remove()
      for (const { marker, savePosition } of pins) {
        marker.removeEventListener('gmp-dragend', savePosition)
        marker.map = null
      }
      updateMarkers.current = null
      modal.close()
    }
  }, [origin, destination])

  useEffect(() => {
    if (loadedMap) updateMarkers.current?.(draft)
  }, [draft, loadedMap])

  return (
    <dialog ref={dialog} className="trip-map-dialog" aria-labelledby="trip-map-title"
      onCancel={(event) => { event.preventDefault(); onClose() }}>
      <h2 id="trip-map-title">Escolher no mapa</h2>
      <div className="trip-map-fields" role="group" aria-label="Ponto a marcar">
        {fields.map(({ key, label, letter }) => (
          <button key={key} type="button" aria-pressed={active === key} onClick={() => setActive(key)}>
            <strong>{letter} · {label}</strong>
            <span>{draft[key] || 'Por escolher'}</span>
          </button>
        ))}
      </div>
      {loadedMap ? (
        <p className="trip-map-hint">
          <span aria-live="polite">
            {active === 'origin' ? 'Clica no mapa para marcar a origem.' : 'Clica no mapa para marcar o destino.'}
          </span>{' '}
          Arrasta a ponta de cada pino até ao ponto exato.
        </p>
      ) : <p role="status">{error || 'A carregar o Google Maps…'}</p>}
      <div hidden={Boolean(error)} className="trip-map-canvas" ref={container} aria-label="Mapa para seleção de pontos" />
      <div className="trip-map-actions">
        <button type="button" className="choose-button" onClick={onClose}>Cancelar</button>
        <button type="button" className="search-button" disabled={!loadedMap} onClick={() => onApply(draft)}>Usar seleção</button>
      </div>
    </dialog>
  )
}
