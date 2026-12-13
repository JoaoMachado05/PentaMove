async function query(document, variables, signal) {
  const response = await fetch('/api/graphql', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ query: document, variables }), signal,
  })
  if (!response.ok) throw new Error('O motor de transportes está indisponível.')
  const payload = await response.json()
  if (payload.errors?.length || !payload.data) throw new Error('Falha ao consultar os dados do motor de transportes.')
  return payload.data
}

export function lineName(route) {
  const name = [...new Set([route.shortName, route.longName].filter(Boolean))].join(' · ')
  return [name, route.termini].filter(Boolean).join(' · ') || route.gtfsId
}

export async function loadLines(signal) {
  const { routes, cpRoutes } = await query(`{
    routes { gtfsId shortName longName agency { gtfsId name } }
    cpRoutes: routes(feeds: ["CP"]) {
      gtfsId
      stops { lat lon }
      patterns { stops { name } }
    }
  }`, {}, signal)

  // Mesma área de cobertura usada pelo filtro GPS do pipeline.
  const northernCpLines = new Map(cpRoutes
    .filter(({ stops }) => stops.length && stops.every(({ lat, lon }) =>
      lat >= 40.8 && lat <= 42.2 && lon >= -9.3 && lon <= -6.1))
    .map(({ gtfsId, patterns }) => {
      // Route.stops não segue a ordem da viagem. Usa a sequência de uma variante.
      const stops = patterns.find((pattern) => pattern.stops.length >= 2)?.stops
      const origin = stops?.[0]?.name
      const destination = stops?.at(-1)?.name
      return [gtfsId, origin && destination ? `${origin} → ${destination}` : gtfsId]
    }))

  return routes
    .filter(({ gtfsId }) => !gtfsId.startsWith('CP:') || northernCpLines.has(gtfsId))
    .map((route) => {
      if (route.gtfsId.startsWith('CP:')) return { ...route, termini: northernCpLines.get(route.gtfsId) }
      if (route.gtfsId.startsWith('GUIMABUS:')) return { ...route, agency: { ...route.agency, name: 'Guimabus' } }
      return route
    })
    .sort((a, b) => lineName(a).localeCompare(lineName(b), 'pt', { numeric: true }))
}

export async function loadPatterns(signal, id) {
  const { route } = await query(`query($id: String!) { route(id: $id) {
    patterns { code headsign name patternGeometry { points } stops { gtfsId name lat lon } }
  } }`, { id }, signal)
  return route?.patterns || []
}

export async function loadTrips(signal, id, date) {
  const { pattern } = await query(`query($id: String!, $date: LocalDate!) { pattern(id: $id) {
    tripsOnServiceDate(serviceDate: $date) {
      trip { gtfsId } start { schedule { time { ... on ArrivalDepartureTime { departure } } } }
    }
  } }`, { id, date }, signal)
  return (pattern?.tripsOnServiceDate || []).map(({ trip, start }) => ({
    id: trip.gtfsId, departure: start?.schedule?.time?.departure,
  })).sort((a, b) => Date.parse(a.departure) - Date.parse(b.departure))
}

export async function loadStopTimes(signal, id) {
  const { trip } = await query(`query($id: String!) { trip(id: $id) {
    stoptimes { scheduledArrival scheduledDeparture stop { name gtfsId } }
  } }`, { id }, signal)
  return trip?.stoptimes || []
}

export async function loadVehicles(signal, lineId) {
  const response = await fetch('/api/vehicles?' + new URLSearchParams({ lineId }), { signal, cache: 'no-store' })
  if (!response.ok) throw new Error('Não foi possível consultar as posições no backend.')
  return response.json()
}
