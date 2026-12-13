import { useEffect, useRef, useState } from 'react'
import { apiKey, importLibrary, mapId } from '../services/googleMaps'

export default function TransitLineMap({ pattern, vehicles }) {
  const container = useRef(null)
  const [view, setView] = useState(null)
  const [error, setError] = useState(apiKey ? '' : 'Configura a chave do Google Maps no frontend para ver o trajeto.')

  useEffect(() => {
    if (!apiKey) return
    let active = true
    async function init() {
      const [{ Map, Polyline }, { AdvancedMarkerElement }, { LatLngBounds }, { encoding }] =
        await Promise.all(['maps', 'marker', 'core', 'geometry'].map((name) => importLibrary(name)))
      if (!active) return
      const map = new Map(container.current, {
        mapId, center: { lat: 41.55, lng: -8.55 }, zoom: 9, streetViewControl: false, mapTypeControl: false,
      })
      setView({ map, Polyline, AdvancedMarkerElement, LatLngBounds, encoding })
    }
    init().catch(() => { if (active) setError('Não foi possível carregar o Google Maps.') })
    return () => { active = false }
  }, [])

  useEffect(() => {
    if (!view || !pattern) return
    const bounds = new view.LatLngBounds()
    const path = view.encoding.decodePath(pattern.patternGeometry?.points || '')
    const line = new view.Polyline({ map: view.map, path, strokeColor: '#087443', strokeWeight: 5 })
    path.forEach((point) => bounds.extend(point))
    const stops = pattern.stops.map((stop) => {
      const position = { lat: stop.lat, lng: stop.lon }
      bounds.extend(position)
      const marker = new view.AdvancedMarkerElement({
        map: view.map, position, title: stop.name, anchorTop: '-50%',
      })
      const dot = document.createElement('span')
      dot.className = 'line-stop-dot'
      marker.append(dot)
      return marker
    })
    if (!bounds.isEmpty()) view.map.fitBounds(bounds, 32)
    return () => {
      line.setMap(null)
      stops.forEach((marker) => { marker.map = null })
    }
  }, [view, pattern])

  useEffect(() => {
    if (!view || !vehicles) return
    const markers = vehicles.map((v) => {
      const marker = new view.AdvancedMarkerElement({
        map: view.map, position: { lat: v.lat, lng: v.lon }, zIndex: 2,
        title: [v.vehicleId, v.headsign].filter(Boolean).join(' · '),
      })
      const badge = document.createElement('span')
      badge.className = 'line-vehicle-pin'
      badge.textContent = v.vehicleType === 'train' ? '🚆' : '🚌'
      marker.append(badge)
      return marker
    })
    return () => markers.forEach((marker) => { marker.map = null })
  }, [view, vehicles])

  return <>
    {error && <p role="status">{error}</p>}
    <div hidden={Boolean(error)} ref={container} className="line-map" aria-label="Trajeto, paragens e veículos da linha" />
    {pattern && !pattern.patternGeometry?.points && <p>Geometria indisponível para esta variante.</p>}
    {vehicles?.length > 0 && <ul className="line-vehicles">{vehicles.map((v) => (
      <li key={v.vehicleId}>
        <button type="button" disabled={!view} onClick={() => {
          view.map.panTo({ lat: v.lat, lng: v.lon })
          view.map.setZoom(16)
        }}>{v.headsign || v.vehicleId} · Localizar</button>
        <span>{v.lat.toFixed(5)}, {v.lon.toFixed(5)}</span>
      </li>
    ))}</ul>}
  </>
}
