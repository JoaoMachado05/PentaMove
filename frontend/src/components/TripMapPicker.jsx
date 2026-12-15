import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { apiKey, importLibrary, mapId } from '../services/googleMaps'
import '../styles/TripMapPicker.css'
import { knownCoordinates } from '../services/routeService'
import { useI18n } from '../i18n/I18nProvider'

const fields = [
  { key: 'origin', label: 'home.originPlaceholder', letter: 'A', color: '#087443' },
  { key: 'destination', label: 'home.destinationPlaceholder', letter: 'B', color: '#172b45' },
]

function formatPoint({ lat, lng }) {
  return `${lat.toFixed(6)}, ${lng.toFixed(6)}`
}

export default function TripMapPicker({ origin, destination, onApply, onClose }) {
  const { t } = useI18n()
  const dialog = useRef(null)
  const container = useRef(null)
  const updateMarkers = useRef(null)
  const [loadedMap, setLoadedMap] = useState(null)
  const [draft, setDraft] = useState({ origin, destination })
  const [active, setActive] = useState('origin')
  const [error, setError] = useState(apiKey ? '' : t('map.noKey'))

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
        mapId,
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
      if (!closed) setError(t('map.loadError'))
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
      <h2 id="trip-map-title">{t('map.title')}</h2>
      <div className="trip-map-fields" role="group" aria-label={t('map.point')}>
        {fields.map(({ key, label, letter }) => (
          <button key={key} type="button" aria-pressed={active === key} onClick={() => setActive(key)}>
            <strong>{letter} · {t(label)}</strong>
            <span>{draft[key] || t('map.notChosen')}</span>
          </button>
        ))}
      </div>
      {loadedMap ? (
        <p className="trip-map-hint">
          <span aria-live="polite">
            {active === 'origin' ? t('map.clickOrigin') : t('map.clickDestination')}
          </span>{' '}
          {t('map.drag')}
        </p>
      ) : <p role="status">{error || t('map.loading')}</p>}
      <div hidden={Boolean(error)} className="trip-map-canvas" ref={container} aria-label={t('map.canvas')} />
      <div className="trip-map-actions">
        <button type="button" className="choose-button" onClick={onClose}>{t('map.cancel')}</button>
        <button type="button" className="search-button" disabled={!loadedMap} onClick={() => onApply(draft)}>{t('map.apply')}</button>
      </div>
    </dialog>
  )
}
