import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {parseCgeBulletins,parseCgeStates,handleCgeBulletins} from '../../cge-bulletins-worker.mjs';
const html=readFileSync(new URL('../fixtures/cge-bulletin.html',import.meta.url),'utf8'),now=Date.parse('2026-10-01T15:00:00Z');
const rows=parseCgeBulletins(html,now);assert.equal(rows.length,1);assert.equal(rows[0].time,Date.parse('2026-10-01T14:49:00Z'));assert.equal(rows[0].sourceId,'56051');assert(rows[0].description.includes('Zonas Norte, Leste e Sul'));assert(rows[0].description.includes('podem superar os 50Km/h'));assert(!rows[0].description.includes('<p>'));
assert.equal(parseCgeBulletins(html,now+7*3600000).length,0);assert.equal(parseCgeBulletins(html,now-3600000).length,0);assert.equal(parseCgeBulletins(html+html,now).length,1);
assert.equal(parseCgeBulletins(html.replace('01/10/2026','31/02/2026'),now).length,0);assert.throws(()=>parseCgeBulletins('<html>Blocked</html>',now));
const newer=html.replaceAll('56051','56052').replaceAll('11:49','11:55');assert.equal(parseCgeBulletins(html+newer,now)[0].sourceId,'56052');
let calls=0;const ok=await handleCgeBulletins(async url=>{calls++;assert.equal(url,'https://www.cgesp.org/v3/noticias.jsp');return new Response(html);},now);assert.equal(ok.status,200);assert.equal((await ok.json()).items.length,1);assert.equal(calls,1);assert.equal(ok.headers.get('access-control-allow-origin'),'*');
const fail=await handleCgeBulletins(async()=>new Response('<html>Unavailable</html>'),now);assert.equal(fail.status,502);assert.equal((await fail.json()).ok,false);
const stale=await handleCgeBulletins(async()=>new Response(html),now+7*3600000);assert.equal(stale.status,200);assert.deepEqual((await stale.json()).items,[]);
console.log('PASS: real CGE fixture, BRT publication time, complete source text, latest-only, dedup, freshness, invalid date/page and explicit upstream failure');
let saved=null,upstream=0;
const cache={match:async()=>saved?.clone(),put:async(_,value)=>{saved=value;}};
const provider=async()=>{upstream++;return new Response(html);};
await handleCgeBulletins(provider,now,cache);const cached=await handleCgeBulletins(provider,now+1000,cache);
assert.equal(upstream,1);assert.equal((await cached.json()).consultedAt,now);
console.log('PASS: successful edge cache avoids duplicate upstream fetches and preserves consultation timestamp');

// Estados de criticidade (boletim real 22/12/2026 17:00, texto oficial):
// alerta por subprefeitura, atenção nas 8 áreas, calor cidade toda;
// menção corrida à Zona Leste no detalhe não vira alerta da zona, e
// término mais antigo não derruba o estado mais novo.
const statesHtml=`<div class="noticia"><a href="noticias.jsp?id=56770"><h1>Estado de alerta para transbordamentos, às 16h57</h1><h2>22/12/2026 17:00 - Terça-feira</h2></a><p><strong>Estado de alerta para transbordamentos:</strong><br>Subprefeituras de Aricanduva/Formosa e Penha: Iminência de transbordamento no Rio Aricanduva - Av. Aricanduva, Zona Leste, às 16h57</p><p><strong>Permanecem em estado de atenção para alagamentos:</strong><br>Zona Leste, desde às 15h06<br>Zona Sudeste, desde às 15h06<br>Zona Sul, desde às 15h06<br>Centro, desde às 16h05<br>Zona Oeste, desde às 16h05<br>Zona Norte, desde às 16h05<br>Marginal Tietê, desde às 16h05<br>Marginal Pinheiros, desde às 16h05</p><p>As áreas de chuva permanecem atuando. A subprefeitura de São Miguel Paulista na Zona Leste, permanece em estado de alerta devido ao transbordamento do Núcleo Jd Helena, desde às 09h44 do dia 16/12/2026.</p><p>A Defesa Civil Municipal colocou toda a cidade em estado de ATENÇÃO para altas temperaturas, a partir das 08h10 da segunda-feira (21/12).</p><div class="barra-compartilhamento"></div></div><div class="noticia"><a href="noticias.jsp?id=56769"><h1>Término</h1><h2>22/12/2026 14:00 - Terça-feira</h2></a><p><strong>Término do Estado de atenção para alagamentos:</strong><br>Zona Norte, das 08h55 às 14h24</p><div class="barra-compartilhamento"></div></div>`;
const parsed=parseCgeStates(statesHtml,Date.parse('2026-12-22T20:30:00Z'));
assert.equal(parsed.states.filter(x=>x.level==='alerta').length,3);
assert.equal(parsed.states.filter(x=>x.level==='atencao'&&x.kind==='alagamento').length,8);
assert.equal(parsed.states.find(x=>x.area==='Zona Leste').level,'atencao');
assert.equal(parsed.states.find(x=>x.area==='Zona Norte').level,'atencao');
assert.equal(parsed.states.find(x=>x.kind==='temperatura').since,'08h10 de 21/12');
assert(parsed.stateKey.includes('alagamento|Subprefeitura de Penha|alerta'));
assert.equal(parseCgeStates(statesHtml,Date.parse('2026-12-23T20:30:00Z')).states.length,0);
console.log('PASS: estados CGE por zona/subprefeitura, calor, término antigo não derruba, sem zona inventada');

// Todos os tipos CGE (frases oficiais reais): calor em ALERTA
// (não só atenção — era o furo de 24/12/2026, cidade toda desde
// 09h55 de 23/12 e o Argos não mostrava), frio, umidade com
// retorno à observação no mesmo boletim, e nenhuma área
// inventada a partir do texto seguinte ao estado de calor.
const heatHtml=`<div class="noticia"><a href="noticias.jsp?id=56808"><h1>Mais uma tarde de forte calor</h1><h2>24/12/2026 15:33 - Quinta-feira</h2></a><p>A Defesa Civil Municipal, com base nos dados meteorológicos do CGE da Prefeitura de São Paulo, mantém toda a cidade em estado de ALERTA para altas temperaturas, desde às 09h55 da última quarta-feira (23).</p><p>A subprefeitura de São Miguel Paulista na Zona Leste, permanece em estado de alerta devido ao transbordamento do Núcleo Jd Helena, desde às 09h44 do dia 16/12/2026.</p><div class="barra-compartilhamento"></div></div>`;
const heat=parseCgeStates(heatHtml,Date.parse('2026-12-24T20:00:00Z'));
assert.equal(heat.states.find(x=>x.kind==='temperatura').level,'alerta');
assert.equal(heat.states.find(x=>x.kind==='temperatura').area,'São Paulo (cidade toda)');
assert.equal(heat.states.find(x=>x.kind==='temperatura').since,'09h55 de 23/12');
assert(!heat.states.some(x=>x.area.includes('de de')));
assert.equal(heat.states.filter(x=>x.kind==='alagamento').length,1);
const coldHtml=`<div class="noticia"><a href="noticias.jsp?id=55622"><h1>Frio</h1><h2>10/08/2026 23:57 - Segunda-feira</h2></a><p>A Defesa Civil Municipal mantém toda a Capital paulista em estado de ALERTA para baixas temperaturas desde o domingo (09/08).</p><div class="barra-compartilhamento"></div></div>`;
const cold=parseCgeStates(coldHtml,Date.parse('2026-08-11T04:00:00Z'));
assert.equal(cold.states[0].kind,'temperatura_baixa');assert.equal(cold.states[0].level,'alerta');
const humHtml=`<div class="noticia"><a href="noticias.jsp?id=52932"><h1>Umidade</h1><h2>30/09/2025 18:05 - Terça-feira</h2></a><p>Às 14h00 a Defesa Civil Municipal decretou estado de atenção para baixa umidade do ar. Às 18h00 a cidade retornou ao estado de observação para baixa umidade do ar.</p><div class="barra-compartilhamento"></div></div>`;
const hum=parseCgeStates(humHtml,Date.parse('2025-09-30T22:00:00Z'));
assert.equal(hum.states.length,1);assert.equal(hum.states[0].kind,'umidade');
assert.equal(hum.states[0].level,'observacao');
console.log('PASS: calor alerta cidade toda, frio, umidade retorno observação, sem área inventada');

// Boletim real 56810 (24/12/2026 18h02): zonas em atenção no formato
// "Zona Leste, 16h45" (sem "desde às") e alerta de extravasamento
// "Estado de alerta, 18h02 Itaim Paulista, Extravasamento..." —
// todos têm que entrar, junto do calor em alerta cidade toda.
const real56810=`<div class="noticia"><a href="noticias.jsp?id=56810"><h1>Estado de alerta para alagamentos, Itaim Paulista, 18h02</h1><h2>24/12/2026 18:02</h2></a><p>As pancadas de chuva seguem atuando na capital.</p><p>Estado de alerta, 18h02</p><p>Itaim Paulista, Extravasamento do Córrego Três Pontes - Av Marechal Tito, nº 7557</p><p>Estado de atenção para alagamentos;</p><p>Zona Leste, 16h45</p><p>Zona Norte, 17h05</p><p>Zona Oeste, 17h05</p><p>Centro, 17h05</p><p>Marginal Tietê, 17h05</p><p>A subprefeitura de São Miguel Paulista na Zona Leste, permanece em estado de alerta devido ao transbordamento do Núcleo Jd Helena, desde às 09h44 do dia 16/12/2026.</p><p>A Defesa Civil Municipal mantém toda a cidade em estado de ALERTA para altas temperaturas, desde às 09h55 da última quarta-feira (23).</p></div>`;
const st56810=parseCgeStates(real56810,Date.parse('2026-12-24T21:30:00Z')).states;
const byArea=Object.fromEntries(st56810.map(s=>[s.kind+'|'+s.area,s]));
assert.equal(byArea['alagamento|Subprefeitura de Itaim Paulista']?.level,'alerta');
assert.equal(byArea['alagamento|Subprefeitura de Itaim Paulista']?.since,'18h02');
for(const z of ['Zona Leste','Zona Norte','Zona Oeste','Centro','Marginal Tietê'])
 assert.equal(byArea['alagamento|'+z]?.level,'atencao',z);
assert.equal(byArea['alagamento|Zona Leste']?.since,'16h45');
assert.equal(byArea['temperatura|São Paulo (cidade toda)']?.level,'alerta');
assert.equal(byArea['temperatura|São Paulo (cidade toda)']?.since,'09h55 de 23/12');
