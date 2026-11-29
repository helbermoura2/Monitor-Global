import test from 'node:test';
import assert from 'node:assert/strict';
import {POINTS,BOXES,forecastPoint,forecastUrl,scanForecast,scanRadar,handleNationalWeatherInObject} from '../../worker/national-weather-monitor.mjs';
const now=Date.UTC(2026,10,28,12),start=now/1000;
const row=p=>({latitude:p.lat,longitude:p.lon,utc_offset_seconds:0,hourly_units:{weather_code:'wmo code'},hourly:{time:Array.from({length:48},(_,i)=>start+i*3600),weather_code:Array.from({length:48},(_,i)=>i===1?96:i===2?95:0)}});
test('national samples cover all 27 UFs and interior, radar boxes bounded',()=>{
 assert.equal(POINTS.filter(p=>p.kind==='capital').length,27);assert.ok(POINTS.length>50&&POINTS.length<=100);
 assert.ok(BOXES.length>6&&BOXES.length<=16);assert.ok(BOXES.every(b=>b[2]-b[0]<=10&&b[3]-b[1]<=10));
 assert.ok(POINTS.some(p=>p.lon< -65));assert.ok(POINTS.some(p=>p.lat< -29));assert.ok(POINTS.some(p=>p.lat>0));
});
test('model signal is forecast only and validates location',()=>{
 const p=POINTS[0],data=row(p),a=forecastPoint(data,p,now);assert.ok(a);assert.deepEqual(a.signals.map(s=>s.code),[96,95]);assert.equal(forecastPoint(row({lat:0,lon:0}),p,now),null);
 assert.equal(new URL(forecastUrl(POINTS.slice(0,2))).searchParams.get('models'),'icon_seamless');
});
test('failed radar sources and forecast batches never become authoritative zeros',async()=>{
 const unavailable=async()=>new Response('no',{status:503});
 const r=await scanRadar(now,unavailable);assert.equal(r.status,'unavailable');assert.equal(r.regions.length,BOXES.length);assert.equal(r.pairs.length,0);
 const f=await scanForecast(now,unavailable);assert.equal(f.status,'unavailable');assert.equal(f.valid,0);
});
test('shared snapshot reserves bounded attempts and refuses arbitrary query',async()=>{
 const m=new Map(),tx={get:async k=>m.get(k),put:async(k,v)=>m.set(k,v)},storage={...tx,transaction:async fn=>fn(tx)};
 let calls=0;const fetcher=async()=>{calls++;return new Response('no',{status:503});};
 const req=new Request('https://test/national-weather-monitor');
 const data=await (await handleNationalWeatherInObject(req,storage,{now,fetcher})).json();
 assert.equal(data.tracking,'catalogue-only');assert.equal(data.forecast.status,'unavailable');assert.equal(data.officialAlert,false);
 const count=calls;assert.ok(count>0);await handleNationalWeatherInObject(req,storage,{now:now+1000,fetcher});assert.equal(calls,count);
 assert.equal((await handleNationalWeatherInObject(new Request(req.url+'?lat=1'),storage,{now,fetcher})).status,400);
});
