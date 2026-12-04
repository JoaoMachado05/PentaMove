'use strict';

(() => {
  const $ = id => document.getElementById(id);
  const HOURS = ['08:00', '13:00', '18:00'];
  const PENTAGON = ['braga', 'guimaraes', 'famalicao', 'barcelos', 'viana'];
  const LAB_CITIES = ['braga', 'guimaraes', 'famalicao', 'barcelos', 'fafe', 'viana'];
  const QUICK = [
    ['braga','guimaraes'], ['guimaraes','braga'], ['braga','barcelos'], ['barcelos','braga'],
    ['braga','famalicao'], ['famalicao','braga'], ['guimaraes','fafe'], ['fafe','guimaraes'],
    ['guimaraes','famalicao'], ['famalicao','guimaraes'], ['barcelos','viana'], ['viana','barcelos']
  ];
  // Mantém os pontos originais das 60 consultas da página autónoma.
  const PENTAGON_POINTS = {
    braga:{...CITIES.braga, name:'Braga'},
    guimaraes:{...CITIES.guimaraes, name:'Guimarães'},
    famalicao:{...CITIES.famalicao, name:'Vila Nova de Famalicão', lat:41.4075},
    barcelos:{...CITIES.barcelos, name:'Barcelos', lon:-8.6186},
    viana:{...CITIES.viana, name:'Viana do Castelo', lat:41.6932}
  };
  const INTEGRATION = [
    ['bragaRail','nineRail','RAIL'], ['bragaRail','famalicaoRail','RAIL'],
    ['bragaRail','vianaRail','RAIL'], ['famalicaoRail','vianaRail','RAIL'],
    ['barcelosRail','vianaRail','RAIL'], ['uminho','viana','TRANSIT',true],
    ['braga','guimaraes','BUS'], ['braga','guimaraes','TRANSIT']
  ];
  const API_PATHS = [API, '/otp/gtfs/v1', '/api/otp/gtfs/v1', '/graphql', 'http://localhost:18080/otp/gtfs/v1'];
  const STATUS = {ok:'Percurso encontrado', warning:'Verificar percurso', missing:'Sem itinerário', walking:'Só a pé', error:'Erro da API'};
  const TABLE_HEAD = '<tr>' + ['Origem → Destino','Modos pedidos','Resultado','Itinerário em destaque',
    'Operadoras','Tempo da API','Observações e routingErrors'].map(label => `<th scope="col">${label}</th>`).join('') + '</tr>';
  const pairs = keys => keys.flatMap(from => keys.filter(to => to !== from).map(to => [from, to]));

  function makeJobs(scope, date, time) {
    const integration = INTEGRATION.map(([from, to, mode, expectMixed]) => ({
      from, to, origin:CITIES[from], destination:CITIES[to], mode, expectMixed,
      date, time, searchWindow:SEARCH_WINDOW
    }));
    if (scope === 'integration') return integration;
    const standalone = scope === 'regression' || scope === 'combined';
    const places = standalone ? PENTAGON_POINTS : CITIES;
    const routes = scope === 'quick' ? QUICK : pairs(standalone ? PENTAGON : LAB_CITIES);
    const hours = standalone || scope === 'day' ? HOURS : [time];
    const regression = hours.flatMap(time => routes.map(([from, to]) => ({
      from, to, origin:places[from], destination:places[to], date, time, mode:'BUS', allowWalkOnly:true
    })));
    return scope === 'combined' ? [...integration, ...regression] : regression;
  }

  function summarizeItinerary(itinerary) {
    const legs = (itinerary.legs || []).map(leg => ({
      mode:leg.mode, from:leg.from?.name, to:leg.to?.name,
      line:routeLabel(leg.route), routeId:leg.route?.gtfsId,
      operator:operatorName(leg.route), hasGeometry:Boolean(leg.legGeometry?.points)
    }));
    const transit = legs.filter(leg => leg.mode !== 'WALK');
    const modes = [...new Set(legs.map(leg => leg.mode).filter(Boolean))];
    const operators = [...new Set(transit.map(leg => leg.operator).filter(Boolean))];
    const warnings = [];
    if (Number.isFinite(itinerary.duration) && itinerary.duration <= 0) warnings.push('Duração inválida');
    if (itinerary.duration > 14400) warnings.push('Duração superior a 4 horas');
    if (itinerary.numberOfTransfers >= 4) warnings.push('4 ou mais transbordos');
    for (const mode of ['BUS', 'RAIL']) {
      const byMode = transit.filter(leg => leg.mode === mode);
      if (byMode.some(leg => !leg.routeId)) warnings.push(`${mode} sem linha identificada`);
      const missing = byMode.filter(leg => !leg.hasGeometry).length;
      if (missing) warnings.push(`${missing} troço(s) ${mode} sem geometria`);
    }
    return {
      start:itinerary.start, end:itinerary.end, durationSeconds:itinerary.duration ?? null,
      durationMinutes:itinerary.duration == null ? null : itinerary.duration / 60,
      transfers:itinerary.numberOfTransfers ?? null, walkDistance:itinerary.walkDistance ?? null,
      legs, modes, operators, warnings
    };
  }

  async function testJob(job, endpoint) {
    const result = {...job, status:'error', total:0, busOnly:0, railOnly:0, mixed:0, walkingOnly:0,
      unexpected:0, multiAgency:0, first:null, modes:[], operators:[], alternatives:[], routingErrors:[], warnings:[]};
    const start = performance.now();
    let plan;
    try { plan = await requestPlan(planVariables(job), endpoint); }
    catch (error) { result.message = error.message; }
    result.responseMs = Math.round(performance.now() - start);
    if (!plan) return result;

    const allowed = TRANSIT_MODES[job.mode];
    const alternatives = (plan.edges || []).map(edge => edge?.node).filter(Boolean).map(summarizeItinerary);
    const valid = [];
    for (const itinerary of alternatives) {
      const bus = itinerary.modes.includes('BUS'), rail = itinerary.modes.includes('RAIL');
      if (itinerary.modes.some(mode => mode !== 'WALK' && !allowed.includes(mode))) {
        result.unexpected++;
        continue;
      }
      if (bus && rail) result.mixed++;
      else if (bus) result.busOnly++;
      else if (rail) result.railOnly++;
      else if (itinerary.modes.includes('WALK')) result.walkingOnly++;
      if (bus || rail) valid.push(itinerary);
    }
    result.first = valid.find(it => it.modes.includes('BUS') && it.modes.includes('RAIL')) || valid[0] || alternatives[0] || null;
    result.alternatives = alternatives;
    result.total = alternatives.length;
    result.withBus = alternatives.filter(it => it.modes.includes('BUS')).length;
    result.withRail = alternatives.filter(it => it.modes.includes('RAIL')).length;
    result.multiAgency = alternatives.filter(it => it.operators.length > 1).length;
    result.modes = [...new Set(alternatives.flatMap(it => it.modes))];
    result.operators = [...new Set(alternatives.flatMap(it => it.operators))];
    result.routingErrors = (plan.routingErrors || []).filter(Boolean);
    if (result.unexpected) result.warnings.push(`${result.unexpected} itinerário(s) com modos de transporte fora do pedido`);
    if (job.expectMixed && !result.mixed) result.warnings.push('O cenário espera autocarro e comboio no mesmo itinerário.');
    result.warnings.push(...(result.first?.warnings || []));
    result.status = valid.length ? 'ok' : result.walkingOnly ? 'walking' : 'missing';
    if (result.unexpected || (valid.length && (result.warnings.length || result.routingErrors.length))) result.status = 'warning';
    return result;
  }

  function stats(results) {
    return {
      found:results.filter(r => r.busOnly + r.railOnly + r.mixed > 0).length,
      missing:results.filter(r => r.status === 'missing').length,
      walking:results.filter(r => r.status === 'walking').length,
      errors:results.filter(r => r.status === 'error').length,
      mixed:results.filter(r => r.mixed > 0).length,
      multiAgency:results.filter(r => r.multiAgency > 0).length
    };
  }

  const requestedModes = r => TRANSIT_MODES[r.mode].join(' + ');
  const modeCounts = r => `${r.total} itinerário(s) · ${r.busOnly} só BUS · ${r.railOnly} só RAIL · ${r.mixed} BUS e RAIL no mesmo itinerário`
    + (r.walkingOnly ? ` · ${r.walkingOnly} só a pé` : '');
  const tripText = trip => trip
    ? `${fmtTime(trip.start)}–${fmtTime(trip.end)} · ${fmtDuration(trip.durationSeconds)} · ${fmtTransfers(trip.transfers)}`
    : '—';
  const errorsText = errors => errors.map(({code, description}) => [code, description].filter(Boolean).join(' — ')).join(' | ');
  const observations = r => [r.message, ...r.warnings, errorsText(r.routingErrors)].filter(Boolean);
  const connectionName = r => `${r.origin.name} → ${r.destination.name}`;
  const itineraryLine = leg => [leg.mode, leg.line, leg.operator].filter(Boolean).join(' · ');
  const modeBadges = modes => modes.map(mode => modeBadge(mode, mode)).join(' ');

  function itineraryDetails(r) {
    if (!r.alternatives.length) return '';
    return `<details class="test-alternatives"><summary>Ver itinerários e troços</summary>${r.alternatives.map(it => `
      <div class="test-alternative">
        <strong>${html(tripText(it))}</strong> ${modeBadges(it.modes)}
        <ul>${it.legs.map(leg => `<li>${html(itineraryLine(leg))} · ${html(leg.from || 'Origem')} → ${html(leg.to || 'Destino')}</li>`).join('')}</ul>
      </div>`).join('')}</details>`;
  }

  function tableRows(results) {
    return results.map(r => `<tr><td><strong>${html(connectionName(r))}</strong><div>${r.date} · ${r.time}</div></td>
      <td>${modeBadges(TRANSIT_MODES[r.mode])}</td>
      <td><span class="testrow-status ${r.status}">${STATUS[r.status]}</span><div>${modeBadges(r.modes)}</div><div>${html(modeCounts(r))}</div></td>
      <td>${html(tripText(r.first))}${itineraryDetails(r)}</td>
      <td>${html(r.operators.join(' · ') || '—')}<div>${r.multiAgency} itinerário(s) multioperador</div></td>
      <td>${r.responseMs} ms</td><td>${html(observations(r).join(' | ') || '—')}</td></tr>`).join('');
  }

  function download(filename, content, type) {
    const url = URL.createObjectURL(new Blob([content], {type}));
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 2000);
  }

  function exportReport(report, type) {
    const name = `otp2_testes_${report.date}`;
    if (type === 'json') {
      download(`${name}.json`, JSON.stringify({...report, summary:stats(report.results)}, null, 2), 'application/json;charset=utf-8');
      return;
    }
    if (type === 'html') {
      const content = `<!doctype html><html lang="pt-PT"><meta charset="utf-8"><title>Relatório OTP2</title>
        <style>body{font:14px system-ui;margin:2rem;color:#23344a}table{border-collapse:collapse;width:100%}td,th{border:1px solid #d8e0e8;padding:.5rem;text-align:left;vertical-align:top}th{background:#eff5fa}summary{cursor:pointer}</style>
        <h1>OTP2 Lab · Relatório de testes</h1><p>${report.date} · ${report.results.length}/${report.jobs.length} consultas · ${html(report.endpoint)}</p>
        <table><thead>${TABLE_HEAD}</thead><tbody>${tableRows(report.results)}</tbody></table></html>`;
      download(`${name}.html`, content, 'text/html;charset=utf-8');
      return;
    }
    const columns = ['origem','destino','data','hora','modos_pedidos','estado','opcoes_total','opcoes_autocarro',
      'opcoes_comboio','so_bus','so_rail','bus_e_rail_no_mesmo_itinerario','modos_devolvidos','operadoras',
      'alternativas_multiplas_operadoras','inicio','fim','duracao_min','transbordos','distancia_pedonal_m','linhas',
      'resposta_ms','avisos','routingErrors'];
    const rows = report.results.map(r => [r.origin.name,r.destination.name,r.date,r.time,requestedModes(r),STATUS[r.status],
      r.total,r.withBus,r.withRail,r.busOnly,r.railOnly,r.mixed,r.modes.join(' + '),r.operators.join(' | '),r.multiAgency,
      r.first?.start,r.first?.end,r.first?.durationMinutes,r.first?.transfers,r.first?.walkDistance,
      r.first?.legs.map(leg => leg.line).filter(Boolean).join(' → '),r.responseMs,[r.message,...r.warnings].filter(Boolean).join(' | '),errorsText(r.routingErrors)]);
    const csv = [columns, ...rows].map(row => row.map(value => '"' + String(value ?? '').replace(/"/g, '""') + '"').join(';')).join('\r\n');
    download(`${name}.csv`, '\ufeff' + csv, 'text/csv;charset=utf-8');
  }

  function bindTests(standalone) {
    const dateInput = $(standalone ? 'date' : 'testDate');
    const scope = $(standalone ? 'scope' : 'testScope');
    const hour = $(standalone ? 'hour' : 'testHour');
    const start = $(standalone ? 'run' : 'startTests');
    const stop = $(standalone ? 'stop' : 'stopTests');
    const progress = $(standalone ? 'progress' : 'testProgress');
    const status = $(standalone ? 'status' : 'testStatus');
    const exports = standalone ? {csv:$('csv'), json:$('json')} : {csv:$('exportCsv'), json:$('exportJson'), html:$('exportHtml')};
    const controls = [start,dateInput,scope,hour,standalone ? $('api') : $('testLines')];
    let report;
    let cancelled = false;
    if (standalone) $('testTableHead').innerHTML = TABLE_HEAD;
    dateInput.value = REFERENCE_DATE;
    scope.onchange = () => { hour.disabled = ['day','regression'].includes(scope.value); };
    scope.onchange();
    for (const [type, button] of Object.entries(exports)) button.onclick = () => exportReport(report, type);
    stop.onclick = () => {
      cancelled = true;
      stop.disabled = true;
      status.textContent = 'A terminar as consultas em curso…';
    };

    function render() {
      const {results, jobs, feedCounts, linesError} = report;
      const counts = stats(results);
      progress.max = jobs.length;
      progress.value = results.length;
      for (const button of Object.values(exports)) button.disabled = !results.length;
      const cards = [
        ['Consultas feitas',`${results.length}/${jobs.length}`], ['Com transporte',counts.found],
        ['Com BUS e RAIL juntos',counts.mixed], ['Sem itinerário',counts.missing], ['Só a pé',counts.walking],
        ['Multioperador',counts.multiAgency], ['Erros da API',counts.errors]
      ];
      const summary = cards.map(([label, count]) => `<div class="test-metric"><b>${count}</b>${label}</div>`).join('');
      if (standalone) {
        $('standaloneSummary').innerHTML = summary;
        $('rows').innerHTML = results.length ? tableRows(results) : '<tr><td colspan="7">A aguardar resultados…</td></tr>';
        return;
      }

      const feeds = feedCounts ? `<div class="test-coverage"><h3>Linhas por feed GTFS</h3><div class="test-feedrows">${Object.entries({...Object.fromEntries(Object.keys(FEED_LABELS).map(id => [id, 0])), ...feedCounts}).map(([id, count]) => `<span class="test-feed">${html(FEED_LABELS[id] || id)} · ${count}</span>`).join('')}</div></div>`
        : linesError ? `<div class="test-coverage">Falha na consulta das linhas · ${html(linesError)}</div>` : '';
      $('testSummary').innerHTML = `<div class="test-grid">${summary}</div>${feeds}`;
      $('testExports').hidden = !results.length;
      $('testDetails').innerHTML = results.map((r, i) => `<article class="testrow">
        <div class="testrow-top"><strong class="testrow-name">${html(connectionName(r))}</strong><span class="testrow-status ${r.status}">${STATUS[r.status]}</span></div>
        <div class="testrow-meta">${r.date} · ${r.time} · Pedido ${requestedModes(r)} · API ${r.responseMs} ms</div>
        <div class="testrow-meta">${modeBadges(r.modes)} ${html(modeCounts(r))}</div>
        <div class="testrow-meta">${html(tripText(r.first))}</div><div class="testrow-meta">${html(r.operators.join(' · '))}</div>
        <div class="testrow-meta">${html(observations(r).join(' | '))}</div>
        ${itineraryDetails(r)}
        <div class="testrow-footer"><span class="testrow-meta">${r.multiAgency} itinerário(s) multioperador</span><button type="button" data-open-test="${i}">Abrir no mapa →</button></div>
      </article>`).join('');
    }

    if (!standalone) $('testDetails').onclick = event => {
      const button = event.target.closest('[data-open-test]');
      if (!button) return;
      const r = report.results[Number(button.dataset.openTest)];
      setPoint('origin', r.origin.lat, r.origin.lon, false, r.from);
      setPoint('destination', r.destination.lat, r.destination.lon, false, r.to);
      $('travelDate').value = r.date;
      $('travelTime').value = r.time;
      $('modeSelect').value = r.mode;
      $('allowWalkOnly').checked = Boolean(r.allowWalkOnly);
      tab('viagens');
      runPlan(false, Boolean(r.mixed));
    };

    start.onclick = async () => {
      if (!dateInput.reportValidity()) return;
      const date = dateInput.value;
      const jobs = makeJobs(scope.value, date, hour.value);
      report = {version:2, date, scope:scope.value, jobs, results:[], generatedAt:new Date().toISOString(), endpoint:API};
      cancelled = false;
      for (const control of controls) control.disabled = true;
      stop.disabled = false;
      render();
      status.textContent = `A iniciar ${jobs.length} consultas…`;
      try {
        if (standalone) {
          const manual = $('api').value.trim();
          const errors = [];
          for (const candidate of manual ? [manual] : API_PATHS) {
            if (cancelled) return;
            try {
              const data = await gql('query { __typename }', undefined, candidate);
              if (!data?.__typename) throw new Error('Resposta sem tipo GraphQL.');
              report.endpoint = candidate;
              break;
            } catch (error) { errors.push(error.message); }
          }
          if (errors.length === (manual ? 1 : API_PATHS.length)) throw new Error(errors.join(' | '));
        } else if ($('testLines').checked) {
          try {
            const data = await gql(ROUTES_QUERY);
            report.feedCounts = {};
            for (const route of data.routes || []) {
              const feed = route?.gtfsId?.split(':')[0];
              if (feed) report.feedCounts[feed] = (report.feedCounts[feed] || 0) + 1;
            }
          } catch (error) { report.linesError = error.message; }
        }

        for (const job of jobs) {
          if (cancelled) break;
          report.results.push(await testJob(job, report.endpoint));
          render();
          status.textContent = `${report.results.length}/${jobs.length} consultas concluídas`;
        }
        const counts = stats(report.results);
        status.textContent = `${cancelled ? 'Bateria interrompida' : 'Bateria concluída'} · ${counts.found} com transporte · ${counts.mixed} com BUS e RAIL no mesmo itinerário · ${counts.missing} sem itinerário · ${counts.errors} erros da API`;
      } catch (error) {
        status.textContent = `Falha ao iniciar as consultas · ${error.message}`;
      } finally {
        report.cancelled = cancelled;
        report.finishedAt = new Date().toISOString();
        if (cancelled && !report.results.length) status.textContent = 'Bateria interrompida.';
        for (const control of controls) control.disabled = false;
        stop.disabled = true;
        scope.onchange();
      }
    };
  }

  document.addEventListener('DOMContentLoaded', () => bindTests(Boolean($('standaloneSummary'))));
})();
