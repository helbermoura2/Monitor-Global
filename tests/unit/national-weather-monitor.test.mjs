import test from 'node:test';
import assert from 'node:assert/strict';
import {POINTS,BOXES,MODELS,combineForecast,forecastPoint,forecastUrl,scanForecast,scanRadar,handleNationalWeatherInObject} from '../../worker/national-weather-monitor.mjs';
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
 await handleNationalWeatherInObject(req,storage,{now:now+10*60000,fetcher});assert.equal(calls,count+BOXES.length);
 await handleNationalWeatherInObject(req,storage,{now:now+30*60000,fetcher});assert.equal(calls,2*count+BOXES.length);
 assert.equal((await handleNationalWeatherInObject(new Request(req.url+'?lat=1'),storage,{now,fetcher})).status,400);
});

test('agreement is same-hour and same-hazard, never a probability',()=>{
 const p=POINTS[0],at=now+3600000,[icon,gfs]=MODELS;
 const data=(code,at)=>({validHours:6,signals:[{code,at}]});
 let result=combineForecast(p,{[icon]:data(96,at),[gfs]:data(95,at)});
 assert.equal(result.signals[0].agreement,'single');
 assert.deepEqual(result.signals[0].hailModels,[icon]);
 assert.deepEqual(result.signals[0].stormModels,[icon,gfs]);
 result=combineForecast(p,{[icon]:data(96,at),[gfs]:data(99,at)});
 assert.equal(result.signals[0].agreement,'both');
 result=combineForecast(p,{[icon]:data(95,at),[gfs]:data(95,at+3600000)});
 assert.ok(result.signals.every(s=>s.agreement==='single'));
 assert.equal(combineForecast(p,{}),null);
});
test('one model failing leaves honest partial nationwide coverage',async()=>{
 const [icon,gfs]=MODELS;
 const fetcher=async url=>{
  const q=new URL(url).searchParams;
  if(q.get('models')===gfs)return new Response('no',{status:503});
  assert.equal(q.get('models'),icon);
  const lats=q.get('latitude').split(',').map(Number),lons=q.get('longitude').split(',').map(Number);
  return Response.json(lats.map((lat,i)=>row({lat,lon:lons[i]})));
 };
 const result=await scanForecast(now,fetcher);
 assert.equal(result.status,'partial');assert.equal(result.valid,POINTS.length);
 assert.equal(result.complete,0);assert.equal(result.modelCoverage[gfs],0);
 assert.ok(result.samples.every(p=>p.models.length===1&&p.signals.every(s=>s.agreement==='single')));
});
test('both model responses are combined across all national samples',async()=>{
 const fetcher=async url=>{
  const q=new URL(url).searchParams,lats=q.get('latitude').split(',').map(Number),lons=q.get('longitude').split(',').map(Number);
  assert.ok(MODELS.includes(q.get('models')));
  return Response.json(lats.map((lat,i)=>row({lat,lon:lons[i]})));
 };
 const result=await scanForecast(now,fetcher);
 assert.equal(result.status,'sampled');assert.equal(result.complete,POINTS.length);
 assert.ok(result.samples.every(p=>p.signals.every(s=>s.agreement==='both')));
});

test('edge-compatible calls refuse source redirects without following them',async()=>{
 const redirects=async (_url,options)=>{
  assert.equal(options.redirect,'manual');
  return new Response(null,{status:302,headers:{location:'https://example.invalid'}});
 };
 const forecast=await scanForecast(now,redirects),radar=await scanRadar(now,redirects);
 assert.equal(forecast.status,'unavailable');assert.equal(radar.status,'unavailable');
 // All-settled scanning intentionally handles exceptions, so count successful option checks.
 let verified=0;
 const checked=async (url,options)=>{const response=await redirects(url,options);verified++;return response;};
 await Promise.all([scanForecast(now,checked),scanRadar(now,checked)]);
 assert.equal(verified,Math.ceil(POINTS.length/16)*MODELS.length+BOXES.length);
});

test('potential requires valid CAPE and vector shear in the same hour above terrain',()=>{
 const point=POINTS[0],data=row(point);
 for(const [field,unit,value] of [['cape','J/kg',1800],['surface_pressure','hPa',950],
  ['wind_speed_850hPa','km/h',20],['wind_direction_850hPa','°',180],
  ['wind_speed_500hPa','km/h',55],['wind_direction_500hPa','°',0]]){
  data.hourly_units[field]=unit;data.hourly[field]=Array(48).fill(value);
 }
 data.hourly.surface_pressure[0]=849;
 data.hourly.wind_direction_500hPa[1]=180;
 data.hourly.cape[2]=null;
 const pointForecast=forecastPoint(data,point,now);
 assert.equal(pointForecast.environmentHours,4);
 assert.deepEqual(pointForecast.potential.map(p=>p.at),[3,4,5].map(h=>now+h*3600000));
 assert.equal(pointForecast.potential[0].shear850500,20.8);
 const combined=combineForecast(point,{[MODELS[0]]:pointForecast});
 assert.equal(combined.potential[0].profiles[0].model,MODELS[0]);
 assert.equal(combined.potential[0].profiles[0].cape,1800);
 assert.equal(combined.environmentHours,4);
});
