import test from 'node:test';
import assert from 'node:assert/strict';
import {handleNationalMeteo,handleNationalMeteoInObject} from '../../worker/national-meteo-ai.mjs';
const req=(kind='profile',ids='cape,cin')=>new Request('https://worker.test/mobile-meteo-ai-order?kind='+kind+'&ids='+ids);
const store=()=>{const m=new Map();const tx={get:async k=>m.get(k),put:async(k,v)=>m.set(k,v)};return {...tx,transaction:async f=>f(tx)}};
const env={NATIONAL_METEO_AI_FREE_CONFIRMED:'true',NATIONAL_METEO_GEMINI_FREE:'true',NATIONAL_METEO_WORKERS_FREE:'true',GEMINI_API_KEY:'fake',AI:{run:async()=>({response:'{"ids":["cin","cape"]}'})}};
const answer=async(r)=>r.json();
test('disabled is local and neither durable nor provider is called',async()=>{
 const r=await handleNationalMeteo(req(),{EARTHQUAKE_ALERTS:{get(){throw Error('unexpected')}}});
 assert.equal((await answer(r)).mode,'rules-local');
 assert.equal((await handleNationalMeteo(new Request(req().url+'&lat=-23'),env)).status,400);
 assert.equal((await handleNationalMeteo(req('profile','cape,cape'),env)).status,400);
});
test('quota reserved before request, malformed Gemini falls back, cache shared',async()=>{
 let calls=0;const s=store(),now=Date.UTC(2026,10,28);
 const f=async()=>{calls++;return new Response('{}')};
 const r=await answer(await handleNationalMeteoInObject(req(),env,s,{now,fetcher:f}));
 assert.equal(r.mode,'workers-ai');assert.deepEqual(r.ids,['cin','cape']);
 assert.equal((await answer(await handleNationalMeteoInObject(req('profile','cin,cape'),env,s,{now,fetcher:f}))).mode,'workers-ai');
 assert.equal(calls,1);assert.equal((await s.get('budget:v1')).daily,2);
 await handleNationalMeteoInObject(req('profile','cape,shear'),env,s,{now,fetcher:f});
 const limited=await answer(await handleNationalMeteoInObject(req('profile','cin,shear'),env,s,{now,fetcher:f}));
 assert.equal(limited.mode,'rules-local');assert.equal(calls,2);
});
test('individual provider gate, no free confirmation and malformed responses preserve local output',async()=>{
 const s=store();let calls=0;
 const f=async()=>{calls++;throw Error('quota')};
 const r=await answer(await handleNationalMeteoInObject(req(),{...env,NATIONAL_METEO_AI_FREE_CONFIRMED:'false'},s,{fetcher:f}));
 assert.equal(r.mode,'rules-local');assert.equal(calls,0);
 const a=await answer(await handleNationalMeteoInObject(req(),{...env,NATIONAL_METEO_GEMINI_FREE:'false',AI:{run:async()=>({response:'{"ids":["cape","cape"]}'})}},s,{fetcher:f}));
 assert.equal(a.mode,'rules-local');assert.deepEqual(a.ids,['cape','cin']);assert.equal(calls,0);
});
