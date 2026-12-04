'use strict';

const POINT_PRESETS = {...CITIES, manual:{name:'Coordenadas personalizadas'}};
const PRESETS = {
  feeds: `query { feeds { feedId publisher { name } agencies { name } } }`,
  routes: `query { routes { gtfsId shortName longName agency { name } } }`,
  near: `query { stopsByRadius(lat: 41.5518, lon: -8.4229, radius: 1000, first: 15) { edges { node { distance stop { gtfsId name lat lon } } } } }`,
  schema: `query { __schema { queryType { name } mutationType { name } } }`,
  plan: `query { planConnection(origin: { location: { coordinate: { latitude: 41.5518, longitude: -8.4229 } } }, destination: { location: { coordinate: { latitude: 41.4425, longitude: -8.2918 } } }, dateTime: { earliestDeparture: "2026-11-02T08:00:00+00:00" }, modes: { direct: [WALK], transit: { transit: [{ mode: BUS }] } }, searchWindow: "PT3H", first: 5) { edges { node { start end duration numberOfTransfers legs { mode from { name } to { name } route { shortName agency { name } } } } } routingErrors { code description } } }`
};
const NEAR_QUERY = `query LabNearby($lat: Float!, $lon: Float!, $radius: Int!) {
  stopsByRadius(lat:$lat, lon:$lon, radius:$radius, first:30) {
    edges { node { distance stop { gtfsId name code lat lon } } }
  }
}`;
const NAME_QUERY = `query LabStopName($name:String) { stops(name:$name) { gtfsId name code lat lon } }`;
// Dados estáticos e horários por percurso, segundo o esquema GTFS GraphQL do OTP 2.10.
const ROUTE_DETAIL_QUERY = `query LabRouteDetail($id: String!) {
  route(id: $id) {
    gtfsId shortName longName mode agency { name }
    patterns { code headsign directionId name patternGeometry { points }
      stops { gtfsId name lat lon }
    }
  }
}`;
const PATTERN_TIMES_QUERY = `query LabPatternTimes($id: String!, $date: LocalDate!) {
  pattern(id: $id) {
    tripsOnServiceDate(serviceDate: $date) {
      trip { gtfsId tripHeadsign }
      start { schedule { time { __typename ... on ArrivalDepartureTime { departure } } } }
      end { schedule { time { __typename ... on ArrivalDepartureTime { arrival } } } }
    }
  }
}`;
const TRIP_TIMES_QUERY = `query LabTripTimes($id: String!) {
  trip(id: $id) { gtfsId tripHeadsign
    stoptimes { scheduledArrival scheduledDeparture stop { name gtfsId } }
  }
}`;
const el = id => document.getElementById(id);
const state = { map:null, markers:{origin:null,destination:null}, stopMarkers:[], mapRoute:null, pickMode:'origin', itineraries:[], lastPlanVars:null, planCursor:null, selectedIndex:-1, lines:[], stops:[], lastRaw:null, busy:false,linesLoaded:false,loadingLines:false,displayedLines:[],selectedLineId:null,lineData:null,selectedPatternCode:null,lineMarkers:[],lineDate:null,lineTimesCache:null,lineRequestToken:0 };
function status(target,msg,kind=''){const e=el(target);e.textContent=msg;e.className='hint'+(kind?' '+kind:'');}
function setBusy(id, busy) {el(id).disabled=busy;}
async function checkStatus(){const e=el('connection');try{const data=await gql('query { __typename }'); if(!data?.__typename)throw new Error('sem resposta'); e.className='connection ok';e.innerHTML='<span class="dot"></span> OTP2 ligado';} catch {e.className='connection off';e.innerHTML='<span class="dot"></span> OTP2 desligado';}}
function tab(name){document.querySelectorAll('.tab').forEach(x=>x.classList.toggle('active',x.dataset.tab===name));document.querySelectorAll('.tabpage').forEach(x=>x.classList.toggle('active',x.id==='panel-'+name));if(state.map) requestAnimationFrame(()=>state.map.resize());if(name==='linhas'&&!state.linesLoaded&&!state.loadingLines)loadLines();}
function getPoint(prefix){const p=prefix==='origin'?'origin':'dest';const lat=el(p+'Lat').valueAsNumber,lon=el(p+'Lon').valueAsNumber;if(!Number.isFinite(lat)||!Number.isFinite(lon)||lat< -90||lat>90||lon< -180||lon>180)throw new Error(`Coordenadas inválidas para ${p==='origin'?'origem':'destino'}.`);return {lat,lon};}
function setPoint(kind,lat,lon,move=true,presetKey='manual'){const p=kind==='origin'?'origin':'dest';el(p+'Lat').value=lat;el(p+'Lon').value=lon;el(p==='origin'?'originPreset':'destinationPreset').value=presetKey;updateMarkers();if(move&&state.map)state.map.flyTo({center:[lon,lat],zoom:12});}
function updateMarkers(){if(!state.map)return;for(const k of ['origin','destination']){if(state.markers[k])state.markers[k].remove();try{const p=getPoint(k==='origin'?'origin':'dest');const d=document.createElement('div');d.className='point-marker'+(k==='destination'?' dest':'');d.title=k==='origin'?'Origem':'Destino';state.markers[k]=new maplibregl.Marker({element:d,draggable:false}).setLngLat([p.lon,p.lat]).addTo(state.map);}catch{}}}
function setPickMode(mode){state.pickMode=mode;el('mapMode').textContent=mode==='origin'?'Clica no mapa para marcar a origem.':'Clica no mapa para marcar o destino.';}
function initMap(){
  if(typeof maplibregl==='undefined'){el('mapMessage').hidden=false;el('mapMessage').textContent='Não foi possível carregar o mapa MapLibre (é necessária ligação à internet). Podes testar a API com coordenadas e a consola GraphQL.';return;}
  try{
    state.map=new maplibregl.Map({container:'map',center:[-8.42,41.53],zoom:10,attributionControl:true,style:{version:8,sources:{osm:{type:'raster',tiles:['https://tile.openstreetmap.org/{z}/{x}/{y}.png'],tileSize:256,attribution:'© OpenStreetMap contributors'}},layers:[{id:'osm-base',type:'raster',source:'osm',minzoom:0,maxzoom:19}]}});
    state.map.addControl(new maplibregl.NavigationControl(),'bottom-right');
    state.map.on('load',()=>{
      state.map.addSource('lab-routes',{type:'geojson',data:{type:'FeatureCollection',features:[]}});
      const colors = getComputedStyle(el('map'));
      const addLayer = (id, mode, paint) => state.map.addLayer({
        id, type:'line', source:'lab-routes', filter:['==',['get','mode'],mode],
        layout:{'line-cap':'round','line-join':'round'}, paint
      });
      addLayer('lab-rail-outline', 'RAIL', {'line-color':'#fff','line-width':9});
      addLayer('lab-rail', 'RAIL', {'line-color':colors.getPropertyValue('--mode-rail').trim(),'line-width':6});
      addLayer('lab-bus', 'BUS', {'line-color':colors.getPropertyValue('--mode-bus').trim(),'line-width':5});
      addLayer('lab-walk', 'WALK', {'line-color':colors.getPropertyValue('--mode-walk').trim(),'line-width':4,'line-dasharray':[0.5,2]});
      updateMapRoute();
      updateMarkers();
    });
    state.map.on('click',ev=>{setPoint(state.pickMode,ev.lngLat.lat,ev.lngLat.lng,false);setPickMode(state.pickMode==='origin'?'destination':'origin');});
    state.map.on('error',()=>{});
  }catch(error){el('mapMessage').hidden=false;el('mapMessage').textContent='Falha na inicialização do mapa: '+error.message;}
}
function decodePolyline(encoded){
  if(!encoded)return []; const coords=[];let index=0,lat=0,lng=0;
  while(index<encoded.length){let result=0,shift=0,b;
    do{if(index>=encoded.length)return [];b=encoded.charCodeAt(index++)-63;if(b<0||b>63||shift>30)return [];result|=(b&31)<<shift;shift+=5;}while(b>=32);
    lat+=result&1?~(result>>1):(result>>1);result=0;shift=0;
    do{if(index>=encoded.length)return [];b=encoded.charCodeAt(index++)-63;if(b<0||b>63||shift>30)return [];result|=(b&31)<<shift;shift+=5;}while(b>=32);
    lng+=result&1?~(result>>1):(result>>1);coords.push([lng/1e5,lat/1e5]);
  }return coords;
}
function lineFeature(mode, coordinates) {
  if (coordinates.length < 2) return null;
  return {type:'Feature', geometry:{type:'LineString', coordinates}, properties:{mode}};
}
function updateMapRoute() {
  const source = state.map?.getSource('lab-routes');
  if (!source) return;
  clearLineMarkers();
  const {features = [], stops = []} = state.mapRoute || {};
  source.setData({type:'FeatureCollection', features});
  for (const stop of stops.slice(0, 250)) {
    const dot = document.createElement('div');
    dot.className = 'line-stop-marker';
    const marker = new maplibregl.Marker({element:dot}).setLngLat([stop.lon, stop.lat])
      .setPopup(new maplibregl.Popup({offset:8}).setText(`${stop.name} · ${stop.gtfsId}`)).addTo(state.map);
    state.lineMarkers.push(marker);
  }
  const points = features.flatMap(feature => feature.geometry.coordinates).concat(stops.map(stop => [stop.lon, stop.lat]));
  if (!points.length) return;
  const bounds = new maplibregl.LngLatBounds(points[0], points[0]);
  for (const point of points) bounds.extend(point);
  state.map.fitBounds(bounds, {padding:65, maxZoom:15, duration:500});
}
function removeRoute() {
  state.mapRoute = null;
  updateMapRoute();
}
function clearStopMarkers(){for(const x of state.stopMarkers)x.remove();state.stopMarkers=[];}
function getPlanVars() {
  const date = el('travelDate').value, time = el('travelTime').value;
  if (!date || !time) throw new Error('Indica data e hora.');
  return planVariables({
    origin:getPoint('origin'), destination:getPoint('dest'), date, time,
    mode:el('modeSelect').value, allowWalkOnly:el('allowWalkOnly').checked,
    first:Number(el('numResults').value), searchWindow:SEARCH_WINDOW, includeSteps:true
  });
}
function renderItineraries() {
  const list = el('itineraryList');
  el('resultCount').textContent = state.itineraries.length;
  if (!state.itineraries.length) {
    list.innerHTML = '<div class="empty">Nenhum itinerário encontrado para estes pontos, data e hora.</div>';
    el('selectedLegs').hidden = true;
    removeRoute();
    return;
  }
  list.innerHTML = state.itineraries.map((it, i) => {
    const legs = it.legs || [];
    const pills = legs.map(leg => modeBadge(leg.mode, routeLabel(leg.route) || modeInfo(leg.mode).label))
      .join('<span class="itin-arrow" aria-hidden="true">→</span>');
    const selected = i === state.selectedIndex;
    return `<button type="button" class="itinerary${selected ? ' selected' : ''}" aria-pressed="${selected}" data-itinerary="${i}">
      <div class="itin-top"><span class="itin-time">${fmtTime(it.start)} – ${fmtTime(it.end)}</span><span class="itin-duration">${fmtDuration(it.duration)}</span></div>
      <div class="itin-route">${pills}</div>
      <div class="itin-foot"><span>${fmtTransfers(it.numberOfTransfers)}</span><span>${fmtDist(it.walkDistance)} a pé</span></div>
    </button>`;
  }).join('') + (state.planCursor ? '<button type="button" class="secondarybtn" id="loadMoreTrips">Ver mais itinerários</button>' : '');
  list.querySelectorAll('[data-itinerary]').forEach(button => button.onclick = () => selectItinerary(Number(button.dataset.itinerary)));
  if (state.planCursor) el('loadMoreTrips').onclick = () => runPlan(true);
}
function selectItinerary(i) {
  const it = state.itineraries[i];
  if (!it) return;
  state.selectedIndex = i;
  for (const button of el('itineraryList').querySelectorAll('[data-itinerary]')) {
    const selected = Number(button.dataset.itinerary) === i;
    button.classList.toggle('selected', selected);
    button.setAttribute('aria-pressed', selected);
  }
  const legs = it.legs || [];
  const features = legs.map(leg => lineFeature(leg.mode, decodePolyline(leg.legGeometry?.points)));
  state.mapRoute = {features:features.filter(Boolean)};
  updateMapRoute();
  const distance = legs.length && legs.every(leg => Number.isFinite(leg.distance))
    ? legs.reduce((total, leg) => total + leg.distance, 0) : null;
  const box = el('selectedLegs');
  box.hidden = false;
  box.innerHTML = `<h3>Detalhes do percurso · ${fmtTime(it.start)}–${fmtTime(it.end)}</h3>
    <div class="hint">${fmtDuration(it.duration)} · ${fmtDist(distance)} no total · ${fmtTransfers(it.numberOfTransfers)} · ${fmtDist(it.walkDistance)} a pé · Espera: ${fmtDuration(it.waitingTime)}</div>`
    + legs.map((leg, index) => {
      const {label, icon, style} = modeInfo(leg.mode);
      const route = [routeLabel(leg.route), operatorName(leg.route)].filter(Boolean).join(' · ');
      const directions = leg.mode === 'WALK' && leg.steps?.length
        ? `<details><summary class="leg-secondary">Ver direções a pé (${leg.steps.length})</summary><div class="leg-secondary">${leg.steps.slice(0, 40).map(step => `• ${html(step.streetName || 'Caminho')} (${fmtDist(step.distance)})`).join('<br>')}</div></details>` : '';
      return `<div class="leg"><div class="leg-icon mode-${style}" aria-hidden="true">${icon}</div>
        <div class="leg-content"><div class="leg-title">${html([label, route].filter(Boolean).join(' · '))}</div>
        <div class="leg-fromto">${fmtTime(leg.start?.scheduledTime)} ${html(leg.from?.name || 'Origem')} → ${fmtTime(leg.end?.scheduledTime)} ${html(leg.to?.name || 'Destino')}</div>
        <div class="leg-secondary">${fmtDuration(leg.duration)} · ${fmtDist(leg.distance)}${leg.headsign ? ' · Sentido: ' + html(leg.headsign) : ''}</div>
        ${features[index] ? '' : '<div class="leg-secondary">Geometria indisponível para este troço.</div>'}${directions}</div></div>`;
    }).join('');
}
async function runPlan(loadMore=false, preferMixed=false){if(state.busy)return;state.busy=true;setBusy('findRoutes',true);status('tripStatus',loadMore?'A pesquisar mais alternativas…':'A calcular trajetos e transbordos…');
  try{const vars=loadMore?{...state.lastPlanVars,after:state.planCursor}:getPlanVars();if(!loadMore){state.itineraries=[];state.selectedIndex=-1;state.lastPlanVars=vars;state.planCursor=null;renderItineraries();}
    const pc=await requestPlan(vars);if(pc.routingErrors?.length)status('tripStatus',pc.routingErrors.map(e=>e.description||e.code).join(' | '),'error');else status('tripStatus',`${pc.edges?.length||0} itinerários devolvidos. Percursos calculados com dados GTFS estáticos.`,'good');
    state.itineraries.push(...(pc.edges||[]).map(x=>x?.node).filter(Boolean));state.planCursor=pc.pageInfo?.hasNextPage?pc.pageInfo.endCursor:null;renderItineraries();
    if (!loadMore && state.itineraries.length) {
      const mixed = preferMixed ? state.itineraries.findIndex(({legs}) =>
        legs?.some(leg => leg.mode === 'BUS') && legs.some(leg => leg.mode === 'RAIL')) : -1;
      selectItinerary(Math.max(0, mixed));
    }
  }catch(e){status('tripStatus','Erro: '+e.message,'error');if(!loadMore)renderItineraries();}
  finally{state.busy=false;setBusy('findRoutes',false);}
}
function showStops(stops,kind){clearStopMarkers();state.stops=stops;el('stopList').innerHTML=stops.length?stops.slice(0,60).map((item,i)=>{const s=item.stop||item;const feed=(s.gtfsId||'').split(':')[0];return `<div class="stoprow"><div class="stop-title">${html(s.name||'Paragem sem nome')}</div><div class="stopmeta">${html(FEED_LABELS[feed]||feed||'GTFS')} · ${html(s.gtfsId||'—')}${item.distance!=null?' · '+fmtDist(item.distance):''}</div><div class="stop-actions"><button data-stop-origin="${i}">Usar como origem</button><button data-stop-dest="${i}">Usar como destino</button><button data-stop-map="${i}">Ver no mapa</button></div></div>`;}).join(''):'<div class="empty">Nenhuma paragem encontrada.</div>';
  el('stopList').querySelectorAll('[data-stop-origin]').forEach(b=>b.onclick=()=>{const s=(state.stops[+b.dataset.stopOrigin].stop||state.stops[+b.dataset.stopOrigin]);setPoint('origin',s.lat,s.lon);tab('viagens');});
  el('stopList').querySelectorAll('[data-stop-dest]').forEach(b=>b.onclick=()=>{const s=(state.stops[+b.dataset.stopDest].stop||state.stops[+b.dataset.stopDest]);setPoint('destination',s.lat,s.lon);tab('viagens');});
  el('stopList').querySelectorAll('[data-stop-map]').forEach(b=>b.onclick=()=>{const s=(state.stops[+b.dataset.stopMap].stop||state.stops[+b.dataset.stopMap]);state.map?.flyTo({center:[s.lon,s.lat],zoom:15});});
  if(state.map){stops.slice(0,60).forEach(item=>{const s=item.stop||item;if(!Number.isFinite(s.lat)||!Number.isFinite(s.lon))return;const d=document.createElement('div');d.className='stop-marker';const m=new maplibregl.Marker({element:d}).setLngLat([s.lon,s.lat]).setPopup(new maplibregl.Popup({offset:10}).setText(`${s.name||'Paragem'} · ${s.gtfsId||''}`)).addTo(state.map);state.stopMarkers.push(m);});}
  status('stopStatus',`${stops.length} paragens encontradas${stops.length>60?' (a mostrar as primeiras 60)':''}.`,'good');
}
async function nearStops(){setBusy('nearStopsBtn',true);status('stopStatus','A pesquisar paragens por distância pedonal…');try{const p=getPoint(el('nearPoint').value==='origin'?'origin':'dest');const data=await gql(NEAR_QUERY,{lat:p.lat,lon:p.lon,radius:Number(el('nearRadius').value)});showStops((data.stopsByRadius?.edges||[]).map(x=>x.node).filter(x=>x?.stop),'near');}catch(e){status('stopStatus','Erro: '+e.message,'error');}finally{setBusy('nearStopsBtn',false);}}
async function searchStops(){const name=el('stopSearch').value.trim();if(name.length<2){status('stopStatus','Escreve pelo menos 2 caracteres.','error');return;}setBusy('searchStopBtn',true);status('stopStatus','A pesquisar paragens…');try{const data=await gql(NAME_QUERY,{name});showStops(data.stops||[],'name');}catch(e){status('stopStatus','Erro: '+e.message,'error');}finally{setBusy('searchStopBtn',false);}}
function updateAgencyFilter() {
  const select=el('agencyFilter');
  const prior=select.value;
  const agencyNames=[...new Set(state.lines.map(r=>r.agency?.name).filter(Boolean))].sort((a,b)=>a.localeCompare(b,'pt-PT'));
  select.replaceChildren(new Option('Todas as operadoras',''),...agencyNames.map(n=>new Option(n,n)));
  select.value=agencyNames.includes(prior)?prior:'';
}
async function loadLines(){
  if(state.loadingLines)return;
  state.loadingLines=true;setBusy('loadLines',true);status('linesStatus','A carregar linhas e operadoras…');
  try {
    const data=await gql(ROUTES_QUERY);
    if(!Array.isArray(data?.routes))throw new Error('A API não devolveu a lista de linhas.');
    state.lines=data.routes.filter(r=>r?.gtfsId);
    state.linesLoaded=true;
    updateAgencyFilter();
    renderLines();
  }catch(e){status('linesStatus','Erro ao carregar as linhas: '+e.message,'error');}
  finally{state.loadingLines=false;setBusy('loadLines',false);}
}
function renderLines(){
  if(state.linesLoaded&&el('agencyFilter').options.length<=1)updateAgencyFilter();
  const q=el('linesFilter').value.trim().toLocaleLowerCase('pt-PT'),ag=el('agencyFilter').value;
  const lines=state.lines.filter(r=>(!ag||r.agency?.name===ag)&&(!q||`${r.shortName||''} ${r.longName||''} ${r.gtfsId||''} ${r.agency?.name||''}`.toLocaleLowerCase('pt-PT').includes(q)));
  state.displayedLines=lines;
  el('linesSummary').innerHTML=`<div class="summaryitem"><b>${state.lines.length}</b>linhas no grafo</div><div class="summaryitem"><b>${lines.length}</b>linhas no filtro</div>`;
  el('lineList').innerHTML=lines.length ? lines.slice(0,120).map((r,i)=>`<button type="button" class="linerow line-button ${state.selectedLineId===r.gtfsId?'selected':''}" data-line-index="${i}"><div class="line-title">${modeBadge(r.mode, routeLabel(r) || r.gtfsId)}</div><div class="linemeta">${html(operatorName(r)||'Sem operadora')} · ${html(r.gtfsId)}</div><div class="line-open">Ver percurso, paragens e horários ›</div></button>`).join(''):'<div class="empty">Sem resultados neste filtro.</div>';
  for(const b of el('lineList').querySelectorAll('[data-line-index]'))b.onclick=()=>selectLine(state.displayedLines[+b.dataset.lineIndex]);
  if(state.linesLoaded)status('linesStatus',`${lines.length} linhas no filtro${lines.length>120?'; a mostrar as primeiras 120 — refina a pesquisa':''}. ${el('agencyFilter').options.length-1} operadoras disponíveis.`,'good');
}
async function selectLine(line){
  if(!line)return;
  const token=++state.lineRequestToken;
  state.selectedLineId=line.gtfsId;state.lineData=null;state.selectedPatternCode=null;state.lineTimesCache=null;
  renderLines();
  el('lineDetails').hidden=false;
  el('lineDetails').innerHTML=`<h3>${html(routeLabel(line)||'Linha')}</h3><p class="hint">A obter os sentidos e as paragens do OTP2…</p>`;
  try{
    const data=await gql(ROUTE_DETAIL_QUERY,{id:line.gtfsId});
    if(token!==state.lineRequestToken)return;
    if(!data?.route)throw new Error('Não foi encontrada esta linha pelo identificador GTFS.');
    state.lineData=data.route;
    const patterns=(data.route.patterns||[]).filter(p=>p?.code);
    state.selectedPatternCode=patterns[0]?.code||null;
    state.lineDate=el('travelDate').value||dateDefault();
    renderLineDetails();
    el('lineDetails').scrollIntoView({behavior:'smooth',block:'start'});
    if(patterns.length)showLinePattern();
  }catch(e){if(token!==state.lineRequestToken)return;el('lineDetails').innerHTML=`<h3>${html(routeLabel(line)||'Linha')}</h3><p class="hint error">Não foi possível carregar os detalhes: ${html(e.message)}</p>`;}
}
function renderLineDetails(){
  const route=state.lineData;if(!route)return;
  const patterns=(route.patterns||[]).filter(p=>p?.code);
  const pat=patterns.find(p=>p.code===state.selectedPatternCode)||patterns[0];
  const stops=pat?.stops||[];
  const directionOptions=patterns.map((p,i)=>{
    const first=p.stops?.[0]?.name||'Origem não indicada';const last=p.stops?.at(-1)?.name||'Destino não indicado';
    const label=`${p.headsign||p.name||`${first} → ${last}`} · variante ${i+1} (${p.stops?.length||0} paragens)`;
    return `<option value="${html(p.code)}"${p.code===pat?.code?' selected':''}>${html(label)}</option>`;
  }).join('');
  el('lineDetails').innerHTML=`
    <div class="line-detail-heading"><h3>${modeBadge(route.mode, routeLabel(route) || route.gtfsId)}</h3><button type="button" id="closeLineDetails" class="textbtn" aria-label="Fechar detalhes">Fechar ✕</button></div>
    <p class="linemeta">${html(operatorName(route)||'Operadora não indicada')} · ${html(route.gtfsId)}</p>
    ${patterns.length?`
      <div class="formgroup"><label for="linePattern">Sentido / variante do percurso</label><select id="linePattern" class="field">${directionOptions}</select></div>
      <div class="hint">${stops.length} paragens neste percurso. As variantes podem ter paragens e geometrias diferentes.</div>
      <div class="formline"><label>Data dos horários<input id="lineDate" type="date" class="field" value="${html(state.lineDate||dateDefault())}" /></label><label style="align-self:end"><button id="loadLineTimes" type="button" class="secondarybtn">Consultar horários</button></label></div>
      <div id="lineTimesStatus" class="hint">Escolhe uma data e clica em «Consultar horários».</div>
      <div id="lineTimes" class="line-timetable"></div>
      <h4>Paragens por ordem</h4><div id="lineStops" class="line-stops-list">${stops.map((s,i)=>`<button type="button" class="line-stop" data-line-stop="${i}"><span class="line-stop-num">${i+1}</span><span><strong>${html(s.name)}</strong><small>${html(s.gtfsId||'')}</small></span><span aria-hidden="true">◎</span></button>`).join('')||'<div class="empty">Sem paragens neste percurso.</div>'}</div>
    `:`<div class="empty">O OTP2 não devolveu variantes de percurso para esta linha.</div>`}
  `;
  el('closeLineDetails').onclick=()=>{state.selectedLineId=null;state.lineData=null;clearLineMarkers();el('lineDetails').hidden=true;removeRoute();renderLines();};
  if(!patterns.length)return;
  el('linePattern').onchange=ev=>{state.selectedPatternCode=ev.target.value;state.lineTimesCache=null;renderLineDetails();showLinePattern();};
  el('lineDate').onchange=ev=>{state.lineDate=ev.target.value;state.lineTimesCache=null;el('lineTimes').innerHTML='';status('lineTimesStatus','Data alterada. Clica em «Consultar horários».');};
  el('loadLineTimes').onclick=loadLineDepartures;
  el('lineStops').querySelectorAll('[data-line-stop]').forEach(b=>b.onclick=()=>{const s=stops[+b.dataset.lineStop];if(Number.isFinite(s.lat)&&Number.isFinite(s.lon))state.map?.flyTo({center:[s.lon,s.lat],zoom:15});});
}
function clearLineMarkers(){for(const marker of state.lineMarkers)marker.remove();state.lineMarkers=[];}
function showLinePattern(){
  const pat=state.lineData?.patterns?.find(p=>p.code===state.selectedPatternCode);
  if(!pat)return;
  clearStopMarkers();
  const stops = (pat.stops || []).filter(stop => Number.isFinite(stop.lat) && Number.isFinite(stop.lon));
  const feature = lineFeature(state.lineData.mode, decodePolyline(pat.patternGeometry?.points));
  state.mapRoute = {features:feature ? [feature] : [], stops};
  updateMapRoute();
  if (!feature && state.map) el('lineStops').insertAdjacentHTML('beforebegin',
    '<p class="hint">Geometria indisponível para esta variante. O mapa mostra as paragens.</p>');
}
async function loadLineDepartures(){
  const code=state.selectedPatternCode;
  const date=el('lineDate').value;
  if(!code||!/^\d{4}-\d{2}-\d{2}$/.test(date)){status('lineTimesStatus','Seleciona uma data válida.','error');return;}
  state.lineDate=date;
  const token=state.lineRequestToken;
  const btn=el('loadLineTimes');btn.disabled=true;
  status('lineTimesStatus','A consultar as circulações deste percurso e desta data…');el('lineTimes').innerHTML='';
  try{
    const data=await gql(PATTERN_TIMES_QUERY,{id:code,date});
    if(token!==state.lineRequestToken||code!==state.selectedPatternCode||date!==state.lineDate)return;
    const trips=(data?.pattern?.tripsOnServiceDate||[]).map(x=>({id:x.trip?.gtfsId,headsign:x.trip?.tripHeadsign,depart:x.start?.schedule?.time?.departure,arrive:x.end?.schedule?.time?.arrival})).filter(x=>x.id).sort((a,b)=>String(a.depart||'').localeCompare(String(b.depart||'')));
    state.lineTimesCache=trips;
    const list=trips.slice(0,120);
    el('lineTimes').innerHTML=list.length?list.map((x,i)=>`<button type="button" class="line-departure" data-trip-index="${i}"><span class="line-departure-time">${fmtTime(x.depart)} → ${fmtTime(x.arrive)}</span><span>${html(x.headsign||'Ver paragens e horários')}</span><span aria-hidden="true">›</span></button>`).join(''):'<div class="empty">Sem circulações programadas para este sentido e esta data, segundo os GTFS carregados.</div>';
    if(trips.length>120)el('lineTimes').insertAdjacentHTML('beforeend',`<p class="hint">A mostrar 120 de ${trips.length} circulações.</p>`);
    status('lineTimesStatus',`${trips.length} circulação(ões) para ${date}. Seleciona uma partida para ver a hora em cada paragem.`,'good');
    el('lineTimes').querySelectorAll('[data-trip-index]').forEach(b=>b.onclick=()=>loadTripStopTimes(state.lineTimesCache[+b.dataset.tripIndex].id,b));
  }catch(e){status('lineTimesStatus','Não foi possível consultar os horários: '+e.message,'error');}
  finally{if(btn.isConnected)btn.disabled=false;}
}
function secToHhmm(n){if(!Number.isFinite(n))return '—';const m=Math.floor(n/60);return `${String(Math.floor(m/60)%24).padStart(2,'0')}:${String(m%60).padStart(2,'0')}${m>=1440?' (+1 dia)':''}`;}
async function loadTripStopTimes(id,button){
  if(!id)return;
  const old=el('lineTripStops');if(old)old.remove();
  const target=document.createElement('div');target.id='lineTripStops';target.className='line-trip-stops';target.textContent='A carregar horários por paragem…';button.insertAdjacentElement('afterend',target);
  try{
    const data=await gql(TRIP_TIMES_QUERY,{id});
    if(!target.isConnected)return;
    const st=data?.trip?.stoptimes||[];
    target.innerHTML=st.length?`<div class="line-trip-stop-title">Horários da circulação (dados estáticos)</div>${st.map((x,i)=>`<div class="line-trip-stop-row"><span>${i+1}. ${html(x.stop?.name||'Paragem')}</span><b>${secToHhmm(x.scheduledDeparture??x.scheduledArrival)}</b></div>`).join('')}`:'<p class="hint">Não foram devolvidos horários por paragem para esta circulação.</p>';
  }catch(e){if(target.isConnected)target.textContent='Não foi possível carregar os horários: '+e.message;}
}
async function runRawQuery(){setBusy('runQuery',true);status('graphqlStatus','A executar consulta…');try{const data=await gql(el('rawQuery').value);state.lastRaw={data};const str=JSON.stringify(state.lastRaw,null,2);el('graphqlResponse').textContent=str.length>160000?str.slice(0,160000)+'\n… resposta truncada na interface (consulta demasiado extensa).':str;status('graphqlStatus',`Consulta concluída (${str.length.toLocaleString('pt-PT')} caracteres).`,'good');}catch(e){state.lastRaw={error:e.message};el('graphqlResponse').textContent=JSON.stringify(state.lastRaw,null,2);status('graphqlStatus','Erro na consulta.','error');}finally{setBusy('runQuery',false);}}
function dateDefault(){const now=new Date();const fmt=new Intl.DateTimeFormat('en-CA',{timeZone:TZ,year:'numeric',month:'2-digit',day:'2-digit'});const parts=Object.fromEntries(fmt.formatToParts(now).filter(p=>p.type!=='literal').map(p=>[p.type,p.value]));const d=new Date(Date.UTC(+parts.year,+parts.month-1,+parts.day));const clock=new Intl.DateTimeFormat('en-GB',{timeZone:TZ,hour:'2-digit',minute:'2-digit',hourCycle:'h23'}).format(now);if(clock>='08:00')d.setUTCDate(d.getUTCDate()+1);while(d.getUTCDay()===0||d.getUTCDay()===6)d.setUTCDate(d.getUTCDate()+1);return d.toISOString().slice(0,10);}
function bind(){for(const btn of document.querySelectorAll('.tab'))btn.addEventListener('click',()=>tab(btn.dataset.tab));
  for(const [id,sel] of [['originPreset','braga'],['destinationPreset','guimaraes']]){el(id).innerHTML=Object.entries(POINT_PRESETS).map(([key,c])=>`<option value="${key}">${html(c.name)}</option>`).join('');el(id).value=sel;el(id).onchange=()=>{const c=POINT_PRESETS[el(id).value];if(c.lat!=null)setPoint(id==='originPreset'?'origin':'destination',c.lat,c.lon,true,el(id).value);};}
  for(const kind of ['origin','dest'])for(const axis of ['Lat','Lon'])el(kind+axis).addEventListener('change',()=>{el(kind==='origin'?'originPreset':'destinationPreset').value='manual';updateMarkers();});
  el('pickOrigin').onclick=()=>setPickMode('origin');el('pickDestination').onclick=()=>setPickMode('destination');
  el('swapPoints').onclick=()=>{const a=getPoint('origin'),b=getPoint('dest');setPoint('origin',b.lat,b.lon,false);setPoint('destination',a.lat,a.lon,false);};
  el('travelDate').value=dateDefault();el('findRoutes').onclick=()=>runPlan(false);
  el('searchStopBtn').onclick=searchStops;el('nearStopsBtn').onclick=nearStops;
  el('stopSearch').addEventListener('keydown',ev=>{if(ev.key==='Enter')searchStops();});
  el('loadLines').onclick=loadLines;el('linesFilter').oninput=renderLines;el('agencyFilter').onchange=renderLines;el('agencyFilter').onfocus=()=>{if(state.linesLoaded&&el('agencyFilter').options.length<=1)updateAgencyFilter();};
  el('sampleQuery').onchange=()=>{el('rawQuery').value=PRESETS[el('sampleQuery').value];};el('rawQuery').value=PRESETS.feeds;el('runQuery').onclick=runRawQuery;
  el('copyJson').onclick=async()=>{try{await navigator.clipboard.writeText(el('graphqlResponse').textContent);status('graphqlStatus','JSON copiado.','good');}catch{status('graphqlStatus','Não foi possível copiar automaticamente. Seleciona o texto para copiar.','error');}};
  el('clearLayers').onclick=()=>{removeRoute();clearStopMarkers();state.selectedIndex=-1;el('selectedLegs').hidden=true;renderItineraries();};
}
window.addEventListener('DOMContentLoaded',()=>{bind();initMap();checkStatus();});
