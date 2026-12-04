'use strict';

// Dados e operações partilhados pelo planeador e pelas duas interfaces de testes.
const API = '/api/graphql';
const TZ = 'Europe/Lisbon';
const REFERENCE_DATE = '2026-11-02'; // Segunda-feira com serviço nos calendários carregados.
const SEARCH_WINDOW = 'PT3H';
const CITIES = {
  braga: { name:'Braga (centro)', lat:41.5518, lon:-8.4229 },
  guimaraes: { name:'Guimarães (centro)', lat:41.4425, lon:-8.2918 },
  famalicao: { name:'Vila Nova de Famalicão (centro)', lat:41.4071, lon:-8.5198 },
  barcelos: { name:'Barcelos (centro)', lat:41.5317, lon:-8.6193 },
  viana: { name:'Viana do Castelo (centro)', lat:41.6946, lon:-8.8329 },
  fafe: { name:'Fafe (Terminal Rodoviário)', lat:41.449341, lon:-8.176047 }, // AVE:CAVfaf_315
  uminho: { name:'Universidade do Minho — Braga', lat:41.55741, lon:-8.397774 }, // TUB_BRAGA:371
  // Coordenadas dos pontos de paragem em gtfs_CP.zip/stops.txt (feed CP).
  bragaRail: { name:'Braga (estação)', lat:41.54859532, lon:-8.434369271 }, // 94_29157
  nineRail: { name:'Nine (estação)', lat:41.45546082, lon:-8.54506881 }, // 94_6007
  famalicaoRail: { name:'Famalicão (estação)', lat:41.40495653, lon:-8.529522021 }, // 94_5074
  barcelosRail: { name:'Barcelos (estação)', lat:41.53664495, lon:-8.608985454 }, // 94_6122
  vianaRail: { name:'Viana do Castelo (estação)', lat:41.69517491, lon:-8.831416649 } // 94_18002
};
const FEED_LABELS = {
  TUBA_BCL:'TUBA · Barcelos', AVE:'Ave Mobilidade', CAV_L1:'Mov Cávado L1',
  CAV_L2:'Cávado L2', MOBIAVE:'MobiAve', TUB_BRAGA:'TUB · Braga',
  GUIMABUS:'GUIMABUS', CP:'CP — Comboios de Portugal'
};
const MODES = {
  WALK: { label:'A pé', icon:'🚶', style:'walk' },
  BUS: { label:'Autocarro', icon:'🚌', style:'bus' },
  RAIL: { label:'Comboio', icon:'🚆', style:'rail' }
};
const TRANSIT_MODES = { BUS:['BUS'], RAIL:['RAIL'], TRANSIT:['BUS','RAIL'] };
const CP_SERVICES = { U:'Urbano (U)', R:'Regional (R)', IR:'InterRegional (IR)', IC:'Intercidades (IC)', AP:'Alfa Pendular (AP)' };
const LEG_ROUTE_FIELDS = 'gtfsId shortName longName agency { name }';
const ROUTES_QUERY = `query LabRoutes { routes { ${LEG_ROUTE_FIELDS} mode } }`;
const PLAN_QUERY = `query LabPlan(
  $origin: PlanLabeledLocationInput!, $destination: PlanLabeledLocationInput!,
  $dateTime: PlanDateTimeInput, $modes: PlanModesInput, $first: Int, $after: String,
  $searchWindow: Duration, $includeSteps: Boolean! = false
) {
  planConnection(origin: $origin, destination: $destination, dateTime: $dateTime, modes: $modes,
    first: $first, after: $after, searchWindow: $searchWindow) {
    edges { node { start end duration numberOfTransfers walkDistance waitingTime
      legs { mode duration distance headsign
        start { scheduledTime } end { scheduledTime }
        from { name lat lon } to { name lat lon }
        route { ${LEG_ROUTE_FIELDS} }
        legGeometry { points }
        steps @include(if: $includeSteps) { streetName relativeDirection distance }
      }
    } }
    pageInfo { hasNextPage endCursor }
    routingErrors { code description }
  }
}`;

const html = value => String(value ?? '').replace(/[&<>"']/g, c => ({
  '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'
})[c]);
const localClock = new Intl.DateTimeFormat('pt-PT', {hour:'2-digit', minute:'2-digit', timeZone:TZ});
const localZone = new Intl.DateTimeFormat('en-GB', {timeZone:TZ, timeZoneName:'longOffset'});
const fmtTime = iso => iso && Number.isFinite(Date.parse(iso)) ? localClock.format(new Date(iso)) : '—';

function fmtDuration(seconds) {
  if (!Number.isFinite(seconds)) return '—';
  const minutes = Math.round(seconds / 60);
  return minutes >= 60 ? `${Math.floor(minutes / 60)}h${String(minutes % 60).padStart(2, '0')}` : `${minutes} min`;
}

function fmtDist(meters) {
  if (!Number.isFinite(meters)) return '—';
  return meters >= 1000 ? `${(meters / 1000).toFixed(1).replace('.', ',')} km` : `${Math.round(meters)} m`;
}

function fmtTransfers(count) {
  if (!Number.isInteger(count)) return 'Transbordos: —';
  return `${count} ${count === 1 ? 'transbordo' : 'transbordos'}`;
}

function modeInfo(mode) {
  return MODES[mode] || { label:mode || 'Modo por indicar', icon:'•', style:'other' };
}

function modeBadge(mode, label = modeInfo(mode).label) {
  const info = modeInfo(mode);
  return `<span class="mode-badge mode-${info.style}" aria-label="${html(info.label + ': ' + label)}"><span aria-hidden="true">${info.icon}</span> ${html(label)}</span>`;
}

function operatorName(route) {
  return route?.agency?.name?.trim() || FEED_LABELS[route?.gtfsId?.split(':')[0]] || '';
}

function routeLabel(route) {
  const short = route?.shortName?.trim();
  const long = route?.longName?.trim();
  if (route?.gtfsId?.startsWith('CP:')) {
    const code = short?.toUpperCase();
    const service = Object.hasOwn(CP_SERVICES, code) ? CP_SERVICES[code] : null;
    if (service) return [service, long === short ? null : long].filter(Boolean).join(' · ');
    // O prefixo 25 identifica as linhas urbanas com nome no GTFS da CP.
    if (route.gtfsId.startsWith('CP:25-')) return ['Urbano', short, long === short ? null : long].filter(Boolean).join(' · ');
  }
  return [short, long === short ? null : long].filter(Boolean).join(' · ');
}

function fmtIsoLocal(date, time) {
  const base = Date.parse(`${date}T${time}:00Z`);
  if (!Number.isFinite(base)) throw new Error('Data/hora inválidas.');
  const offsetAt = ms => (localZone.formatToParts(new Date(ms)).find(part => part.type === 'timeZoneName').value
    .replace('GMT', '') || '+00:00');
  const atOffset = offset => Date.parse(`${date}T${time}:00${offset}`);
  const offset = offsetAt(atOffset(offsetAt(base)));
  // Confirma a hora local para rejeitar o intervalo que salta no início da hora de verão.
  if (offsetAt(atOffset(offset)) !== offset) {
    throw new Error('A hora indicada não existe em Portugal continental nessa data.');
  }
  return `${date}T${time}:00${offset}`;
}

function planVariables({origin, destination, date, time, mode, allowWalkOnly = false,
  first = 5, searchWindow, includeSteps = false}) {
  const location = ({lat, lon}) => ({location:{coordinate:{latitude:lat, longitude:lon}}});
  const modes = mode === 'WALK' ? {direct:['WALK'], directOnly:true} : {
    direct:allowWalkOnly ? ['WALK'] : [],
    transitOnly:!allowWalkOnly,
    transit:{access:['WALK'], egress:['WALK'], transfer:['WALK'],
      transit:TRANSIT_MODES[mode].map(mode => ({mode}))}
  };
  return {
    origin:location(origin), destination:location(destination),
    dateTime:{earliestDeparture:fmtIsoLocal(date, time)}, modes, first, searchWindow, includeSteps
  };
}

async function gql(query, variables, endpoint = API) {
  try {
    const response = await fetch(endpoint, {
      method:'POST', headers:{'Content-Type':'application/json', Accept:'application/json'},
      body:JSON.stringify({query, variables}), signal:AbortSignal.timeout(120000)
    });
    const raw = await response.text();
    let payload;
    try { payload = JSON.parse(raw); }
    catch {
      if (!response.ok) throw new Error(`HTTP ${response.status} ${response.statusText}`);
      throw new Error(`Resposta inválida (HTTP ${response.status}): ${raw.slice(0, 240)}`);
    }
    if (!response.ok) throw new Error(`HTTP ${response.status}: ${JSON.stringify(payload).slice(0, 450)}`);
    if (payload.errors?.length) throw new Error(payload.errors.map(error => error.message).join(' | '));
    return payload.data;
  } catch (error) {
    if (error.name === 'TimeoutError') throw new Error('A consulta excedeu 120 segundos.');
    throw error;
  }
}

async function requestPlan(variables, endpoint = API) {
  const data = await gql(PLAN_QUERY, variables, endpoint);
  if (!data?.planConnection) throw new Error('A API não devolveu planConnection.');
  return data.planConnection;
}
