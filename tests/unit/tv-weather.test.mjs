import test from 'node:test';import assert from 'node:assert/strict';import {createTvWeather} from '../../worker/tv-weather.mjs';
const now=1800000000000,start=Math.floor(now/3600000)*3600000,req=()=>new Request('https://internal/tv-weather');
const data=()=>({ok:true,loc:{lat:-23.555,lng:-46.635},at:now,generatedAt:now,expiresAt:now+3600000,hourly:[{start,temperature:22,feels:23,humidity:81,wind:12,gust:19,condition:'Cloudy'}]});
test('hourly TV summary shares fixed-point product reads, preserves nulls and does not pretend daily conditions are current',async()=>{let calls=0;const h=createTvWeather({clock:()=>now,cache:()=>null,read:async r=>{calls++;const u=new URL(r.url);assert.equal(u.pathname,'/rain-weather');assert.equal(u.searchParams.get('lat'),'-23.555');assert.equal(u.searchParams.get('lng'),'-46.635');const d=data();d.hourly[0].gust=null;return Response.json(d);}});const rows=await Promise.all(Array.from({length:100},()=>h(req(),{}).then(r=>r.json())));assert.equal(calls,1);assert(rows.every(r=>r.ok&&r.area==='liberdade'&&r.current.gust===null));assert.equal(rows[0].current.wind,12);assert(rows[0].expiresAt<=start+3600000);});
test('expired models, another point and source failures never become zero-valued weather',async()=>{for(const d of [{...data(),loc:{lat:-23.55,lng:-46.63}},{...data(),generatedAt:now-5400001},{...data(),expiresAt:now-1},{ok:false}]){const h=createTvWeather({clock:()=>now,cache:()=>null,read:async()=>Response.json(d)});const r=await(await h(req(),{})).json();assert.equal(r.ok,false);assert.equal(r.current,undefined);}});
test('cold cache retains original reference time; unsupported methods cannot spend provider budget',async()=>{const m=new Map(),cache={match:async k=>m.get(k.url)?.clone(),put:async(k,v)=>m.set(k.url,v.clone())};let calls=0;const opts={clock:()=>now,cache:()=>cache,read:async()=>{calls++;return Response.json(data());}};await createTvWeather(opts)(req(),{});const body=await(await createTvWeather(opts)(req(),{})).json();assert.equal(body.at,now);assert.equal(calls,1);assert.equal((await createTvWeather(opts)(new Request(req(),{method:'POST'}),{})).status,405);assert.equal(calls,1);});

test('Open-Meteo weather_code becomes the English condition key consumers map to Portuguese',async()=>{
 const time=new Date(now-3*3600000).toISOString().slice(0,16);
 for(const [code,key] of [[0,'Clear'],[2,'PartlyCloudy'],[51,'Drizzle'],[65,'HeavyRain'],[95,'Thunderstorms'],[999,null]]){
  const h=createTvWeather({clock:()=>now,cache:()=>null,fetchFn:async()=>Response.json({current:{time,temperature_2m:23.4,apparent_temperature:26.9,relative_humidity_2m:90,weather_code:code,wind_speed_10m:8.8,wind_gusts_10m:20.9}})});
  const r=await(await h(req(),{})).json();
  assert.equal(r.source,'Open-Meteo');assert.equal(r.current.condition,key,`code ${code}`);
 }
});

test('precise sensation: 31C/48%/3km/h midday reads about 32C, never the solar-inflated 37C',async()=>{
 const {preciseFeels}=await import('../../worker/tv-weather.mjs');
 assert.ok(Math.abs(preciseFeels(31,48,3)-32.2)<0.2,`got ${preciseFeels(31,48,3)}`);
 assert.ok(preciseFeels(31,48,3)>=32&&preciseFeels(31,48,3)<=34);
 assert.ok(Math.abs(preciseFeels(35,33,3.9)-35.3)<0.2);
 assert.ok(Math.abs(preciseFeels(27,64,3.7)-28.4)<0.2);
 assert.ok(preciseFeels(30,85,5)>36);
 assert.ok(preciseFeels(5,60,30)<1);
 assert.equal(preciseFeels(20,60,3),20);
});
test('Liberdade tarja regression: Open-Meteo apparent 37C is ignored, MET Norway delta leads',async()=>{
 const time=new Date(now-3*3600000).toISOString().slice(0,16);
 const hourStart=new Date(Math.floor(now/3600000)*3600000).toISOString();
 let metUserAgent=null;
 const fetchFn=async(url,options)=>{
  if(String(url).includes('api.met.no')){
   metUserAgent=options?.headers?.['User-Agent'];
   return Response.json({properties:{timeseries:[{time:hourStart,data:{instant:{details:{air_temperature:30.9,apparent_air_temperature:32.7,relative_humidity:48.2,wind_speed:1.9}}}}]}});
  }
  assert.ok(!String(url).includes('apparent_temperature'),'solar apparent_temperature must not even be requested');
  return Response.json({current:{time,temperature_2m:31,apparent_temperature:37,relative_humidity_2m:48,weather_code:1,wind_speed_10m:3,wind_gusts_10m:12}});
 };
 const h=createTvWeather({clock:()=>now,cache:()=>null,fetchFn});
 const r=await(await h(req(),{})).json();
 assert.equal(r.current.temperature,31);assert.equal(r.current.humidity,48);assert.equal(r.current.wind,3);
 assert.ok(r.current.feels>=32&&r.current.feels<=34,`feels ${r.current.feels} must be 32-34, not 37`);
 assert.equal(r.current.feels,32.8);assert.equal(r.current.feelsSource,'MET Norway');
 assert.match(metUserAgent,/ArgosOrbis/);
});
test('without MET Norway the heat-index fallback still keeps 31C/48%/3km/h near 32C',async()=>{
 const time=new Date(now-3*3600000).toISOString().slice(0,16);
 const fetchFn=async(url)=>{
  if(String(url).includes('api.met.no'))throw Error('offline');
  return Response.json({current:{time,temperature_2m:31,apparent_temperature:37,relative_humidity_2m:48,weather_code:0,wind_speed_10m:3,wind_gusts_10m:12}});
 };
 const r=await(await createTvWeather({clock:()=>now,cache:()=>null,fetchFn})(req(),{})).json();
 assert.ok(r.current.feels>=32&&r.current.feels<=34,`feels ${r.current.feels}`);
 assert.equal(r.current.feelsSource,'precise-index');
});
test('Rainbow fallback cannot bring back an inflated provider feels-like',async()=>{
 const d=data();d.hourly[0]={start,temperature:31,feels:37,humidity:48,wind:3,gust:12,condition:'MostlyClear'};
 const h=createTvWeather({clock:()=>now,cache:()=>null,fetchFn:async()=>{throw Error('offline');},read:async()=>Response.json(d)});
 const r=await(await h(req(),{})).json();
 assert.equal(r.source,'Rainbow Weather');
 assert.ok(r.current.feels>=32&&r.current.feels<=34,`feels ${r.current.feels}`);
});
