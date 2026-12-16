
const API = '/api/graphql'


/**
 * Centros das cinco cidades do Pentágono Urbano. A pesquisa de moradas (Nominatim) devolve para
 * algumas cidades o centro do concelho (ex.: Viana do Castelo fica a 4 km da cidade, sem paragens
 * à volta) e o motor de rotas responde NO_STOPS_IN_RANGE. Para estas cidades usa-se o centro da cidade.
 */
const CITY_CENTRES = {
  braga: { lat: 41.5510583, lon: -8.4280045, label: 'Braga' },
  barcelos: { lat: 41.5314496, lon: -8.6192306, label: 'Barcelos' },
  guimaraes: { lat: 41.4417677, lon: -8.2955712, label: 'Guimarães' },
  'vila nova de famalicao': { lat: 41.4087313, lon: -8.4927761, label: 'Vila Nova de Famalicão' },
  famalicao: { lat: 41.4087313, lon: -8.4927761, label: 'Vila Nova de Famalicão' },
  'viana do castelo': { lat: 41.6935131, lon: -8.828277, label: 'Viana do Castelo' },
}

function normalizeName(value) {
  return value
    .trim()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
}


export function knownCoordinates(address) {
  const name = normalizeName(address)
  if (Object.hasOwn(CITY_CENTRES, name)) return CITY_CENTRES[name]

  const pair = address.trim().match(/^([-+]?\d+(?:\.\d+)?)\s*,\s*([-+]?\d+(?:\.\d+)?)$/)
  if (!pair) return null
  const lat = Number(pair[1])
  const lon = Number(pair[2])
  return Math.abs(lat) <= 90 && Math.abs(lon) <= 180 ? { lat, lon } : null
}

async function geocodeLocation(address) {
  const query = address.trim()
  const coordinates = knownCoordinates(query)
  if (coordinates) return coordinates

  const candidates = [query]

  // Se existir código postal, tenta pesquisar só o código postal e a localidade.
  const postalMatch = query.match(/\b\d{4}-\d{3}\s+[^,]+/)

  if (postalMatch) {
    candidates.push(postalMatch[0])
    candidates.push(`${postalMatch[0]}, Portugal`)
  }

  // Tenta também as partes finais da morada, que normalmente
  // identificam a localidade.
  const parts = query
    .split(',')
    .map((part) => part.trim())
    .filter(Boolean)

  if (parts.length > 1) {
    candidates.push(`${parts.slice(-2).join(', ')}, Portugal`)
    candidates.push(`${parts[parts.length - 1]}, Portugal`)
  }

  const tried = new Set()

  for (const candidate of candidates) {
    if (tried.has(candidate.toLowerCase())) continue
    tried.add(candidate.toLowerCase())

    const response = await fetch(
      `/api/geocoding/search?q=${encodeURIComponent(candidate)}`
    )

    if (!response.ok) {
      throw new Error(
        `Erro HTTP ${response.status} ao pesquisar a morada.`
      )
    }

    const results = await response.json()

    if (Array.isArray(results) && results.length > 0) {
      const result = results[0]

      return {
        lat: result.latitude,
        lon: result.longitude,
        label: result.displayName,
      }
    }
  }

  throw new Error(
    `Não foi encontrado o endereço "${address}". ` +
    'Experimenta indicar a localidade ou o código postal.'
  )
}



const PLAN_QUERY = `
  query PlanRoutes(
    $origin: PlanLabeledLocationInput!,
    $destination: PlanLabeledLocationInput!,
    $dateTime: PlanDateTimeInput,
    $modes: PlanModesInput,
    $first: Int,
    $searchWindow: Duration
  ) {
    planConnection(
      origin: $origin,
      destination: $destination,
      dateTime: $dateTime,
      modes: $modes,
      first: $first,
      searchWindow: $searchWindow
    ) {
      edges {
        node {
          start
          end
          duration
          numberOfTransfers
          legs {
            mode
            duration
            distance
            headsign
            start { scheduledTime }
            end { scheduledTime }
            from { name }
            to { name }
            route {
              gtfsId
              shortName
              longName
              agency { name }
              mode
            }
          }
        }
      }
      routingErrors { code description }
    }
  }
`



function formatLocalDateTime(date, time) {
  const localZone = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Europe/Lisbon',
    timeZoneName: 'longOffset',
  })

  const offsetAt = (timestamp) =>
    localZone
      .formatToParts(new Date(timestamp))
      .find((part) => part.type === 'timeZoneName')
      .value.replace('GMT', '') || '+00:00'

  const base = Date.parse(`${date}T${time}:00Z`)

  if (!Number.isFinite(base)) {
    throw new Error('A data ou a hora indicada não é válida.')
  }

  const atOffset = (offset) => Date.parse(`${date}T${time}:00${offset}`)
  const offset = offsetAt(atOffset(offsetAt(base)))

  if (offsetAt(atOffset(offset)) !== offset) {
    throw new Error('A hora indicada não existe em Portugal continental nessa data.')
  }

  return `${date}T${time}:00${offset}`
}

function getOperator(leg) {
  const agency = leg.route?.agency?.name?.trim() || ''
  const feed = leg.route?.gtfsId?.split(':')[0]?.toUpperCase() || ''

  const operators = {
    TUB_BRAGA: { code: 'TUB', name: 'TUB' },
    GUIMABUS: { code: 'GUIMABUS', name: 'GUIMABUS' },
    CP: { code: 'CP', name: 'CP' },
    TUBA_BCL: {
      code: 'TUBA_BCL',
      name: agency || 'TUBA_BCL',
    },
    AVE: {
      code: 'AVE',
      name: agency || 'Ave Mobilidade',
    },
    CAV_L1: {
      code: 'CAV_L1',
      name: agency || 'Mov Cávado L1',
    },
    CAV_L2: {
      code: 'CAV_L2',
      name: agency || 'Cávado L2',
    },
    MOBIAVE: {
      code: 'MOBIAVE',
      name: agency || 'MobiAve',
    },
  }

  if (operators[feed]) {
    return operators[feed]
  }

  const normalizedAgency = agency
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toUpperCase()

  if (normalizedAgency.includes('COMBOIOS DE PORTUGAL')) {
    return { code: 'CP', name: agency }
  }

  if (normalizedAgency.includes('TRANSPORTES URBANOS DE BRAGA')) {
    return { code: 'TUB', name: agency }
  }

  return {
    code: feed || agency || leg.mode || 'OUTRO',
    name: agency || feed || leg.mode || 'Outro',
  }
}

function formatTime(value) {
  if (!value) return '--:--'

  const date = new Date(value)

  if (Number.isNaN(date.getTime())) return '--:--'

  return new Intl.DateTimeFormat('pt-PT', {
    hour: '2-digit',
    minute: '2-digit',
    timeZone: 'Europe/Lisbon',
  }).format(date)
}

function formatDuration(seconds) {
  const minutes = Math.round(seconds / 60)

  if (minutes < 60) return `${minutes} min`

  return `${Math.floor(minutes / 60)}h${String(minutes % 60).padStart(2, '0')}`
}

function normalizeRoute(node, index, originAddress, destinationAddress) {
  const rawLegs = node.legs || []

  const legs = rawLegs.map((leg, legIndex) => {
    const mode = leg.mode === 'RAIL'
      ? 'Comboio'
      : leg.mode === 'BUS'
        ? 'Autocarro'
        : leg.mode === 'WALK'
          ? 'A pé'
          : leg.mode || 'Outro'

    const routeLabel = [
      leg.route?.shortName,
      leg.route?.longName,
      leg.headsign,
    ]
      .filter((value, i, all) => value && all.indexOf(value) === i)
      .join(' · ')

    const operatorInfo = leg.mode === 'WALK'
      ? { code: 'WALK', name: 'A pé' }
      : getOperator(leg)

    const rawOrigin = leg.from?.name || ''
    const rawDestination = leg.to?.name || ''

    const isGenericOrigin =
      /^origin$/i.test(rawOrigin.trim())

    const isGenericDestination =
      /^destination$/i.test(rawDestination.trim())

    const legOrigin =
      legIndex === 0 && isGenericOrigin
        ? originAddress
        : rawOrigin

    const legDestination =
      legIndex === rawLegs.length - 1 && isGenericDestination
        ? destinationAddress
        : rawDestination

    const fallbackLabel = `${legOrigin || 'Origem'} → ${
      legDestination || 'Destino'
    }`

    return {
      operator: operatorInfo.name,
      operatorCode: operatorInfo.code,
      mode,
      label: routeLabel || fallbackLabel,
      origin: legOrigin,
      destination: legDestination,
      departure: formatTime(leg.start?.scheduledTime),
      arrival: formatTime(leg.end?.scheduledTime),
      duration: leg.duration,
    }
  })

  const firstLeg = rawLegs[0]
  const lastLeg = rawLegs[rawLegs.length - 1]

  return {
    id: `otp-${index}-${firstLeg?.start?.scheduledTime || node.start || ''}`,
    tag: '',
    departure: formatTime(firstLeg?.start?.scheduledTime || node.start),
    arrival: formatTime(lastLeg?.end?.scheduledTime || node.end),
    duration: formatDuration(node.duration),
    transfers: node.numberOfTransfers ?? 0,
    price: null,
    legs,
  }
}

async function quoteFare(leg) {
  if (leg.mode === 'A pé' || leg.operatorCode === 'WALK') {
    return {
      ...leg,
      price: 0,
      fareType: 'SEM_CUSTO',
      fareDescription: 'Percurso a pé',
    }
  }

  const params = new URLSearchParams({
    operatorCode: leg.operatorCode,
    origin: leg.origin,
    destination: leg.destination,
  })

  try {
    const response = await fetch(`/api/fares/quote?${params}`)

    if (!response.ok) {
      return {
        ...leg,
        price: null,
        fareType: null,
        fareError: 'Tarifa indisponível para este operador.',
      }
    }

    const quote = await response.json()

    return {
      ...leg,
      price: Number(quote.amount),
      fareType: quote.fareType,
      fareDescription: quote.description,
    }
  } catch {
    return {
      ...leg,
      price: null,
      fareType: null,
      fareError: 'Não foi possível consultar a tarifa.',
    }
  }
}

const DEPARTURES_QUERY = `
  query Departures(
    $origin: PlanLabeledLocationInput!,
    $destination: PlanLabeledLocationInput!,
    $dateTime: PlanDateTimeInput,
    $modes: PlanModesInput,
    $first: Int,
    $searchWindow: Duration
  ) {
    planConnection(origin: $origin, destination: $destination, dateTime: $dateTime, modes: $modes,
                   first: $first, searchWindow: $searchWindow) {
      edges { node { start legs { mode start { scheduledTime } } } }
    }
  }
`

/**
 * Horas de partida que existem mesmo nesse dia, entre a origem e o destino (só as horas, sem preços:
 * é rápido). Se o dia for hoje, começa agora. Devolve ['06:09', '06:25', ...] por ordem.
 * O motor já esconde as partidas que não servem (sair mais cedo para chegar à mesma hora).
 */
export async function listDepartures({ origin, destination, date, signal }) {
  const [from, to] = await Promise.all([geocodeLocation(origin), geocodeLocation(destination)])
  const now = new Date()
  const isToday = date === new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Lisbon' }).format(now)
  const start = isToday
    ? new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/Lisbon', hour: '2-digit', minute: '2-digit' }).format(now)
    : '00:00'
  const startMinutes = Number(start.slice(0, 2)) * 60 + Number(start.slice(3, 5))

  // O motor devolve no máximo umas dezenas de opções por pedido: com o dia inteiro de uma vez, cortava as
  // partidas da manhã. Por isso pergunta-se em blocos de 6 horas (em paralelo) e juntam-se as horas.
  const blocks = []
  for (let begin = startMinutes; begin < 24 * 60; begin = Math.floor(begin / 360) * 360 + 360) {
    const end = Math.min(24 * 60, Math.floor(begin / 360) * 360 + 360)
    blocks.push({ time: `${String(Math.floor(begin / 60)).padStart(2, '0')}:${String(begin % 60).padStart(2, '0')}`, minutes: end - begin })
  }

  const modes = {
    direct: [],
    transitOnly: true,
    transit: { access: ['WALK'], egress: ['WALK'], transfer: ['WALK'], transit: [{ mode: 'BUS' }, { mode: 'RAIL' }] },
  }
  const results = await Promise.all(blocks.map(async (block) => {
    const response = await fetch(API, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      signal,
      body: JSON.stringify({
        query: DEPARTURES_QUERY,
        variables: {
          origin: { location: { coordinate: { latitude: from.lat, longitude: from.lon } } },
          destination: { location: { coordinate: { latitude: to.lat, longitude: to.lon } } },
          dateTime: { earliestDeparture: formatLocalDateTime(date, block.time) },
          modes,
          first: 50,
          searchWindow: `PT${Math.max(30, block.minutes)}M`,
        },
      }),
    })
    const payload = await response.json()
    if (!response.ok || payload.errors?.length) {
      throw new Error(payload.errors?.map((e) => e.message).join(' | ') || `Erro HTTP ${response.status}`)
    }
    return (payload.data?.planConnection?.edges || [])
      .map(({ node }) => formatTime(node.legs?.[0]?.start?.scheduledTime || node.start))
  }))

  const times = results.flat().filter((time) => time !== '--:--' && time >= start)
  return [...new Set(times)].sort()
}

/**
 * Procura os percursos que partem entre `time` e `time + windowMinutes` (ex.: manhã das 6h às 12h).
 * Devolve-os por ordem de partida. O motor já esconde as opções que partem mais cedo para chegar
 * à mesma hora (não fazem sentido para o passageiro).
 */
export async function searchRoutes({ origin, destination, date, time, windowMinutes = 720, endTime = null }) {
  const [originCoordinates, destinationCoordinates] = await Promise.all([
    geocodeLocation(origin),
    geocodeLocation(destination),
  ])

  if (Number(originCoordinates.lat) === Number(destinationCoordinates.lat) &&
      Number(originCoordinates.lon) === Number(destinationCoordinates.lon)) {
    throw new Error('A origem e o destino têm de ser diferentes.')
  }

  const variables = {
    origin: {
      location: {
        coordinate: {
          latitude: originCoordinates.lat,
          longitude: originCoordinates.lon,
        },
      },
    },
    destination: {
      location: {
        coordinate: {
          latitude: destinationCoordinates.lat,
          longitude: destinationCoordinates.lon,
        },
      },
    },
    dateTime: {
      earliestDeparture: formatLocalDateTime(date, time),
    },
    modes: {
      direct: [],
      transitOnly: true,
      transit: {
        access: ['WALK'],
        egress: ['WALK'],
        transfer: ['WALK'],
        transit: [{ mode: 'BUS' }, { mode: 'RAIL' }],
      },
    },
    first: 20,
    searchWindow: `PT${Math.max(30, Math.round(windowMinutes))}M`,
  }

  const response = await fetch(API, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
    body: JSON.stringify({ query: PLAN_QUERY, variables }),
    signal: AbortSignal.timeout(120000),
  })

  const payload = await response.json()

  if (!response.ok) {
    throw new Error(`Erro HTTP ${response.status} ao consultar o motor de rotas.`)
  }

  if (payload.errors?.length) {
    throw new Error(payload.errors.map((error) => error.message).join(' | '))
  }

  const connection = payload.data?.planConnection

  if (!connection) {
    throw new Error('O motor de rotas não devolveu resultados de planeamento.')
  }

  const routes = (connection.edges || []).map(({ node }, index) =>
  normalizeRoute(node, index, origin, destination)
)

const pricedRoutes = await Promise.all(
  routes.map(async (route) => {
    const legs = await Promise.all(
      route.legs.map(quoteFare)
    )

    const transportLegs = legs.filter(
      (leg) => leg.mode !== 'A pé'
    )

    const hasAllPrices =
      transportLegs.length > 0 &&
      transportLegs.every(
        (leg) =>
          leg.fareType === 'SIMULADA' &&
          Number.isFinite(leg.price) &&
          leg.price > 0
      )

    return {
      ...route,
      legs,
      price: hasAllPrices
        ? Number(
            transportLegs
              .reduce((sum, leg) => sum + leg.price, 0)
              .toFixed(2)
          )
        : null,
      fareType: hasAllPrices ? 'SIMULADA' : null,
    }
  })
)

  if (routes.length === 0) {
    const detail = connection.routingErrors?.map((error) => error.description).filter(Boolean)

    throw new Error(
      detail?.length
        ? `Não foram encontrados percursos. ${detail.join(' ')}`
        : 'Não foram encontrados percursos para esta data e hora. Experimenta outra hora.'
    )
  }

  return pricedRoutes
    .filter((route) => route.departure >= time && (!endTime || route.departure < endTime))
    .sort((a, b) => a.departure.localeCompare(b.departure))
}
