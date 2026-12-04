/* OTP2 Lab: bateria automática de testes, executada exclusivamente no navegador. */
'use strict';
(function () {
  const KEYS = ['braga','guimaraes','famalicao','barcelos','fafe','viana'];
  const QUICK = [
    ['braga','guimaraes'],['guimaraes','braga'],
    ['braga','barcelos'],['barcelos','braga'],
    ['braga','famalicao'],['famalicao','braga'],
    ['guimaraes','fafe'],['fafe','guimaraes'],
    ['guimaraes','famalicao'],['famalicao','guimaraes'],
    ['barcelos','viana'],['viana','barcelos']
  ];
  const REFERENCED_FEEDS = ['TUBA_BCL','AVE','CAV_L1','CAV_L2','MOBIAVE','TUB_BRAGA','GUIMABUS'];
  const escape = text => html(text);
  const $ = id => document.getElementById(id);
  let report = null;
  let running = false;
  let cancelRequested = false;

  function jobs(scope,date,hour) {
    const pairs = scope === 'quick' ? QUICK : KEYS.flatMap(from=>KEYS.filter(to=>to!==from).map(to=>[from,to]));
    const times = scope === 'day' ? ['08:00','13:00','18:00'] : [hour];
    return times.flatMap(time=>pairs.map(([origin,destination])=>({origin,destination,date,time})));
  }
  function makeQuery(job) {
    const a=CITIES[job.origin], b=CITIES[job.destination];
    const departure=`${job.date}T${job.time}:00${tzOffset(job.date,job.time)}`;
    return `query BrowserTest {
      planConnection(
        origin:{location:{coordinate:{latitude:${a.lat},longitude:${a.lon}}}}
        destination:{location:{coordinate:{latitude:${b.lat},longitude:${b.lon}}}}
        dateTime:{earliestDeparture:"${departure}"}
        modes:{direct:[WALK],transit:{transit:[{mode:BUS}]}}
        first:5
      ) {
        edges { node { start end walkDistance numberOfTransfers
          legs { mode from { name } to { name } route { gtfsId shortName agency { name } } legGeometry { points } }
        } }
        routingErrors { code description }
      }
    }`;
  }
  function summarizeItinerary(it) {
    const legs=it.legs || [];
    const bus=legs.filter(l=>l.mode==='BUS');
    const ops=[...new Set(bus.map(l=>l.route?.agency?.name).filter(Boolean))];
    const feeds=[...new Set(bus.map(l=>l.route?.gtfsId?.split(':')[0]).filter(Boolean))];
    const lines=bus.map(l=>`${l.route?.shortName||'?'} (${l.route?.agency?.name||'?'})`);
    const startMs=Date.parse(it.start),endMs=Date.parse(it.end);
    const minutes=Number.isFinite(startMs)&&Number.isFinite(endMs)?Math.round((endMs-startMs)/60000):null;
    const warning=[];
    if(minutes!==null && minutes<=0) warning.push('Duração inválida');
    if(minutes!==null && minutes>240) warning.push('Duração superior a 4 horas');
    if(bus.some(l=>!l.route?.gtfsId)) warning.push('Autocarro sem linha identificada');
    const missingGeometry=bus.filter(l=>!l.legGeometry?.points).length;
    if(missingGeometry) warning.push(`${missingGeometry} troço(s) de autocarro sem geometria`);
    return {start:it.start,end:it.end,durationMinutes:minutes,buses:bus.length,transfers:Number.isInteger(it.numberOfTransfers)?it.numberOfTransfers:Math.max(0,bus.length-1),walkDistance:it.walkDistance??null,operators:ops,feeds,lines,warnings:warning};
  }
  async function testJob(job) {
    const r={...job,originName:CITIES[job.origin].name,destinationName:CITIES[job.destination].name,status:'error',total:0,withBus:0,multiAgency:0,first:null,alternatives:[],routingErrors:[],message:''};
    try {
      const data=await gql(makeQuery(job));
      const p=data?.planConnection;
      if(!p) throw new Error('A API não devolveu planConnection.');
      r.routingErrors=(p.routingErrors||[]).map(e=>`${e.code||'Erro'}: ${e.description||''}`);
      r.alternatives=(p.edges||[]).map(x=>x.node).filter(Boolean).map(summarizeItinerary);
      r.total=r.alternatives.length;
      r.withBus=r.alternatives.filter(it=>it.buses>0).length;
      r.multiAgency=r.alternatives.filter(it=>it.operators.length>1).length;
      r.first=r.alternatives.find(it=>it.buses>0)||r.alternatives[0]||null;
      r.status=r.withBus>0?'ok':r.total>0?'walking':'missing';
      r.message=r.routingErrors.join('; ');
      if(r.routingErrors.length&&!r.total)r.status='missing';
      if(r.first?.warnings?.length&&r.status==='ok')r.status='warning';
    } catch(e) {r.message=e.message;r.status='error';}
    return r;
  }
  function stats(rs) {
    const count=status=>rs.filter(x=>x.status===status).length;
    return {executed:rs.length,ok:count('ok'),warning:count('warning'),missing:count('missing'),walking:count('walking'),error:count('error'),multiAgency:rs.filter(x=>x.multiAgency>0).length,
      busAlternatives:rs.reduce((n,x)=>n+x.withBus,0)};
  }
  function duration(m){return m==null?'—':m<60?`${m} min`:`${Math.floor(m/60)}h${String(m%60).padStart(2,'0')}`;}
  function formatWhen(iso){return iso?fmtTime(iso):'—';}
  function statusClass(s){return ['ok','missing','warning','error'].includes(s)?s:'warning';}
  function statusText(s){return ({ok:'Percurso encontrado',warning:'Verificar percurso',missing:'Sem itinerário',walking:'Só a pé',error:'Erro API'})[s]||s;}
  function render() {
    if(!report)return;
    const rs=report.results,s=stats(rs);
    const total=report.jobs.length;
    $('testProgress').value=total?Math.round(s.executed/total*100):0;
    const cards=[['Consultas feitas',`${s.executed}/${total}`],['Com autocarro',s.ok+s.warning],['Sem itinerário',s.missing],['Erros da API',s.error],['Entre operadoras',s.multiAgency],['Avisos de viagem',s.warning+s.walking]];
    let coverage='';
    if(report.lines){
      const distinct=Object.keys(report.lines.feedCounts).length;
      coverage=`<div class="test-coverage"><h3>GTFS no servidor: ${report.lines.total} linhas · ${distinct}/7 feeds</h3><div class="test-feedrows">${REFERENCED_FEEDS.map(id=>`<span class="test-feed">${escape(FEED_LABELS[id]||id)}: ${report.lines.feedCounts[id]||0}</span>`).join('')}</div></div>`;
    } else if(report.linesError){coverage=`<div class="test-coverage">Falha na consulta das linhas: ${escape(report.linesError)}</div>`;}
    $('testSummary').innerHTML=`<div class="test-grid">${cards.map(([name,value])=>`<div class="test-metric"><b>${value}</b>${name}</div>`).join('')}</div>${coverage}`;
    $('testDetails').innerHTML=rs.length?`<h3>Resultados por ligação</h3>`+rs.map((r,i)=>{
      const first=r.first;
      const primary=first?`${formatWhen(first.start)}–${formatWhen(first.end)} · ${duration(first.durationMinutes)} · ${first.transfers} transbordo(s)`:'Sem viagem calculada';
      const route=first?.lines?.length?`<div class="testrow-meta">${escape(first.lines.join(' → '))}</div>`:'';
      const warnings=first?.warnings?.length?`<div class="testrow-meta">⚠ ${escape(first.warnings.join('; '))}</div>`:'';
      return `<div class="testrow"><div class="testrow-top"><div class="testrow-name">${escape(r.originName)} → ${escape(r.destinationName)}</div><span class="testrow-status ${statusClass(r.status)}">${statusText(r.status)}</span></div><div class="testrow-meta">${escape(r.date)} · ${escape(r.time)} · ${escape(primary)} · ${r.withBus} opção(ões) de autocarro</div>${route}${warnings}${r.message?`<div class="testrow-meta">${escape(r.message)}</div>`:''}<div class="testrow-footer"><span class="testrow-meta">${r.multiAgency} alternativa(s) entre operadoras</span><button type="button" data-open-test="${i}">Abrir no mapa →</button></div></div>`;
    }).join(''):'<div class="empty">Ainda não existem resultados.</div>';
    $('testDetails').querySelectorAll('[data-open-test]').forEach(btn=>btn.onclick=()=>openInMap(Number(btn.dataset.openTest)));
    $('testExports').hidden=rs.length===0;
  }
  async function start() {
    if(running)return;
    const date=$('testDate').value,hour=$('testHour').value,scope=$('testScope').value;
    if(!/^\d{4}-\d{2}-\d{2}$/.test(date)){status('testStatus','Seleciona uma data válida.','error');return;}
    const allJobs=jobs(scope,date,hour);
    report={version:1,tool:'OTP2 Lab — Testes automáticos',generatedAt:new Date().toISOString(),date,scope,hour,jobs:allJobs,lines:null,linesError:null,results:[],cancelled:false};
    running=true;cancelRequested=false;
    $('startTests').disabled=true;$('stopTests').disabled=false;
    render();
    status('testStatus',`A iniciar ${allJobs.length} consultas ao OTP2…`);
    if($('testLines').checked){
      try{const data=await gql(ROUTES_QUERY);const routes=data.routes||[];const feedCounts={};for(const r of routes){const id=r.gtfsId?.split(':')[0];if(id)feedCounts[id]=(feedCounts[id]||0)+1;}
        report.lines={total:routes.length,feedCounts};
      }catch(e){report.linesError=e.message;}
      render();
    }
    // Duas consultas em paralelo: mantém a interface responsiva sem sobrecarregar o OTP2.
    let next=0;
    async function worker(){while(!cancelRequested&&next<allJobs.length){const job=allJobs[next++];const result=await testJob(job);report.results.push(result);render();status('testStatus',`${report.results.length}/${allJobs.length} consultas terminadas. ${stats(report.results).multiAgency} ligação(ões) com alternativas de várias operadoras.`);}}
    try{await Promise.all([worker(),worker()]);}
    finally{
      report.cancelled=cancelRequested;
      report.finishedAt=new Date().toISOString();
      running=false;$('startTests').disabled=false;$('stopTests').disabled=true;
      const s=stats(report.results);
      status('testStatus',`${cancelRequested?'Teste interrompido':'Bateria concluída'}: ${s.ok+s.warning} ligação(ões) com autocarro, ${s.missing} sem itinerário, ${s.error} erro(s) da API.`,s.error?'error':'good');
      render();
    }
  }
  function openInMap(i) {
    if(!report?.results?.[i])return;
    const r=report.results[i]; const a=CITIES[r.origin],b=CITIES[r.destination];
    setPoint('origin',a.lat,a.lon,false,r.origin);setPoint('destination',b.lat,b.lon,false,r.destination);
    $('travelDate').value=r.date;$('travelTime').value=r.time;$('modeSelect').value='BUS';$('allowWalkOnly').checked=false;
    tab('viagens');runPlan(false);
  }
  function download(filename,content,type) {
    const blob=new Blob([content],{type}),url=URL.createObjectURL(blob);
    const link=document.createElement('a');link.href=url;link.download=filename;document.body.appendChild(link);link.click();link.remove();setTimeout(()=>URL.revokeObjectURL(url),10000);
  }
  function csvValue(v) {return '"'+String(v??'').replace(/"/g,'""')+'"';}
  function exportCsv() {
    if(!report)return;
    const headings=['origem','destino','data','hora','estado','opcoes_total','opcoes_autocarro','alternativas_multiplas_operadoras','inicio','fim','duracao_min','transbordos','distancia_pedonal_m','linhas','operadoras','avisos','erros'];
    const rows=report.results.map(r=>[r.originName,r.destinationName,r.date,r.time,r.status,r.total,r.withBus,r.multiAgency,r.first?.start,r.first?.end,r.first?.durationMinutes,r.first?.transfers,r.first?.walkDistance,r.first?.lines.join(' → '),r.first?.operators.join(' | '),r.first?.warnings.join(' | '),[r.message,...r.routingErrors].filter(Boolean).join(' | ')]);
    download(`otp2_testes_${report.date}.csv`,'\ufeff'+[headings,...rows].map(row=>row.map(csvValue).join(';')).join('\r\n'),'text/csv;charset=utf-8');
  }
  function exportJson() {if(report)download(`otp2_testes_${report.date}.json`,JSON.stringify({...report,summary:stats(report.results)},null,2),'application/json;charset=utf-8');}
  function exportHtml() {
    if(!report)return;
    const rows=report.results.map(r=>`<tr><td>${escape(r.originName)} → ${escape(r.destinationName)}</td><td>${escape(r.date)} ${escape(r.time)}</td><td>${escape(statusText(r.status))}</td><td>${r.withBus}</td><td>${r.multiAgency}</td><td>${escape(r.first?.lines.join(' → ')||'—')}</td><td>${escape(r.message||r.first?.warnings.join('; ')||'')}</td></tr>`).join('');
    const sums=stats(report.results);
    const file=`<!doctype html><html lang="pt-PT"><meta charset="utf-8"><title>Relatório de testes OTP2 — ${escape(report.date)}</title><style>body{font:14px system-ui,sans-serif;margin:30px;color:#23344a}h1{color:#1766a2}table{border-collapse:collapse;width:100%}td,th{border:1px solid #d8e0e8;padding:9px;text-align:left}th{background:#eff5fa}tr:nth-child(even){background:#f8fafc}.meta{color:#61758a;line-height:1.6}</style><h1>OTP2 Lab · Relatório de testes</h1><p class="meta">Emitido em ${escape(report.finishedAt||report.generatedAt)} · Data pesquisada: ${escape(report.date)} · Perfil: ${escape(report.scope)}<br>Consultas: ${sums.executed} · Com autocarro: ${sums.ok+sums.warning} · Sem itinerário: ${sums.missing} · Erros API: ${sums.error} · Com alternativas entre operadoras: ${sums.multiAgency}</p><table><thead><tr><th>Ligação</th><th>Consulta</th><th>Resultado</th><th>Alternativas com BUS</th><th>Alternativas multioperadora</th><th>Linhas do itinerário selecionado</th><th>Observações</th></tr></thead><tbody>${rows}</tbody></table><p class="meta">Dados GTFS estáticos. As datas de funcionamento e os horários podem ser provisórios. «Sem itinerário» não prova erro. Resultados obtidos no servidor OTP2 local.</p></html>`;
    download(`otp2_relatorio_${report.date}.html`,file,'text/html;charset=utf-8');
  }
  document.addEventListener('DOMContentLoaded',()=>{
    $('testDate').value=$('travelDate').value||'2026-11-02';
    $('startTests').addEventListener('click',start);
    $('stopTests').addEventListener('click',()=>{cancelRequested=true;$('stopTests').disabled=true;status('testStatus','A interromper após terminar as consultas em curso…');});
    $('exportCsv').addEventListener('click',exportCsv);
    $('exportJson').addEventListener('click',exportJson);
    $('exportHtml').addEventListener('click',exportHtml);
  });
})();
