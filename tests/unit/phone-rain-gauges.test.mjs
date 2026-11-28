import test from 'node:test';import assert from 'node:assert/strict';
import {normalizeRainGauges,parseCemadenPayload} from '../../android-mobile/app/src/main/assets/phone-rain-gauges.mjs';
import {handleMobilePluviometers} from '../../weather-observations-worker.mjs';
const now=Date.parse('2026-11-28T18:42:00Z'),updated='2026-11-28 18:40:44 UTC';
const row={sigla:'CEMADEN',tipoestacao:'Pluviométrica',idestacao:2983,codestacao:'260140901A',uf:'PE',cidade:'BARREIROS',nomeestacao:'Barreiros',longitude:-35.199,latitude:-8.813,acumulado:0};
test('zero and missing are distinct; snapshot never impersonates observation time',()=>{
 const {items,snapshotAt}=normalizeRainGauges({atualizado:updated,estacao:[row,{...row,idestacao:2984,acumulado:null},{...row,idestacao:2985,acumulado:31.4},{...row,idestacao:2986,acumulado:-9999}]},now);
 assert.equal(snapshotAt,Date.parse('2026-11-28T18:40:44Z'));assert.deepEqual(items.map(s=>s.rain24Mm),[0,null,31.4,null]);assert.deepEqual(items.map(s=>s.rainBand),['zero','missing','high','missing']);assert(items.every(s=>s.observedAt===null));
});
test('expired, future, impossible timestamps and duplicate station handling',()=>{
 for(const atualizado of ['2026-11-28 17:40:44 UTC','2026-11-28 19:40:44 UTC','2026-02-30 18:40:44 UTC','invalid'])assert.throws(()=>normalizeRainGauges({atualizado,estacao:[row]},now));
 assert.equal(normalizeRainGauges({atualizado:updated,estacao:[row,row,{...row,idestacao:42,latitude:null}]},now).items.length,1);
});
test('fixed public relay only; inert JSONP, CORS, rejected invalid queries',async()=>{
 const url=new URL('https://worker/mobile-pluviometers'),body='estacoes('+JSON.stringify([{atualizado:updated,estacao:[row]}])+')';
 const response=await handleMobilePluviometers(url,async u=>{assert.equal(u,'https://resources.cemaden.gov.br/dados/311_24.json');return new Response(body,{headers:{'Content-Type':'application/json'}});});
 assert.equal(response.status,200);assert.match(response.headers.get('content-type'),/^text\/plain/);assert.equal(response.headers.get('x-content-type-options'),'nosniff');assert.equal(parseCemadenPayload(await response.text()).estacao.length,1);
 assert.equal((await handleMobilePluviometers(new URL(url+'?url=evil'),()=>{throw Error('must not fetch')})).status,400);
 assert.equal((await handleMobilePluviometers(url,async()=>new Response('<html>',{headers:{'Content-Type':'text/html'}}))).status,502);
});
