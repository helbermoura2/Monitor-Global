import {telegramIsBrazil} from './brazil-boundary.mjs';
import {discover} from '../android-mobile/app/src/main/assets/inpe-radar-catalog.mjs';
import {selectTrackingPair} from '../android-mobile/app/src/main/assets/phone-storm-tracker.mjs';
import {normalizeHail} from '../android-mobile/app/src/main/assets/phone-hail-model.mjs';
import {windVector} from '../android-mobile/app/src/main/assets/phone-models-advanced.mjs';
import {readBoundedText} from './http.mjs';

export const PATH='/national-weather-monitor',POLICY='national-meteo-v1';
export const FORECAST_INTERVAL=2*3600000,RADAR_INTERVAL=30*60000;
const RETRY_INTERVAL={forecast:30*60000,radar:10*60000},SCAN_LEASE=5*60000;
export const MODELS=['icon_seamless','ncep_gfs_seamless'];
const FORECAST_SOURCE='Open-Meteo / DWD ICON + NOAA GFS';
const HOUR=3600000;
const POTENTIAL_FIELDS={cape:'J/kg',surface_pressure:'hPa',wind_speed_850hPa:'km/h',wind_direction_850hPa:'°',
 wind_speed_500hPa:'km/h',wind_direction_500hPa:'°'};
export const POTENTIAL_LIMITS=Object.freeze({cape:1000,shear850500:15});
const capitals=[
 ['AC',-9.97,-67.81],['AL',-9.67,-35.74],['AP',.03,-51.07],['AM',-3.12,-60.02],['BA',-12.97,-38.5],['CE',-3.73,-38.52],['DF',-15.79,-47.88],['ES',-20.32,-40.34],['GO',-16.68,-49.25],['MA',-2.53,-44.30],['MT',-15.60,-56.10],['MS',-20.47,-54.62],['MG',-19.92,-43.94],['PA',-1.46,-48.50],['PB',-7.12,-34.86],['PR',-25.43,-49.27],['PE',-8.05,-34.88],['PI',-5.09,-42.8],['RJ',-22.91,-43.17],['RN',-5.79,-35.21],['RS',-30.03,-51.23],['RO',-8.76,-63.90],['RR',2.82,-60.67],['SC',-27.59,-48.55],['SP',-23.55,-46.63],['SE',-10.91,-37.07],['TO',-10.18,-48.33]];
export const POINTS=capitals.map(([id,lat,lon])=>({id,lat,lon,kind:'capital'}));
for(let lat=-32;lat<=4;lat+=4)for(let lon=-72;lon<=-32;lon+=4){
 if(telegramIsBrazil(lat,lon)&&POINTS.every(p=>Math.hypot(p.lat-lat,p.lon-lon)>1.25))POINTS.push({id:'grid:'+lat+':'+lon,lat,lon,kind:'grid'});
}
export const BOXES=[];
for(let south=-34;south<6;south+=10)for(let west=-74;west< -34;west+=10){
 const box=[west,south,west+10,south+10];
 if(POINTS.some(p=>p.lat>=south&&p.lat<=south+10&&p.lon>=west&&p.lon<=west+10))BOXES.push(box);
}
const validRequest=r=>r.method==='GET'&&new URL(r.url).pathname===PATH&&new URL(r.url).search==='';
const json=(data,status=200)=>Response.json(data,{status,headers:{'Access-Control-Allow-Origin':'*','Cache-Control':'no-store'}});
async function boundedJSON(url,fetcher,max=300000){
 const c=new AbortController(),timer=setTimeout(()=>c.abort(),12000);
 // Workers accepts manual redirects. Reject redirects by requiring a successful direct response.
 try{const r=await fetcher(url,{signal:c.signal,redirect:'manual',headers:{Accept:'application/json'}});if(!r.ok||Number(r.headers.get('content-length')||0)>max)throw Error('source');return JSON.parse(await readBoundedText(r,max,10000));}finally{clearTimeout(timer);}
}
export function forecastUrl(points,model=MODELS[0]){
 if(!MODELS.includes(model))throw Error('unknown weather model');
 const u=new URL('https://api.open-meteo.com/v1/forecast');
 u.search=new URLSearchParams({latitude:points.map(p=>p.lat.toFixed(3)).join(','),longitude:points.map(p=>p.lon.toFixed(3)).join(','),models:model,hourly:['weather_code',...Object.keys(POTENTIAL_FIELDS)].join(','),wind_speed_unit:'kmh',timezone:'GMT',timeformat:'unixtime',forecast_days:'2'}).toString();return u.href;
}
function environment(data,at){
 const i=data.hourly.time.indexOf(at/1000);
 const get=name=>data.hourly[name][i];
 const cape=get('cape'),pressure=get('surface_pressure');
 if(!Number.isFinite(cape)||cape<0||cape>15000||!Number.isFinite(pressure)||pressure<=850||pressure>1100)return null;
 const lower=windVector(get('wind_speed_850hPa'),get('wind_direction_850hPa'));
 const upper=windVector(get('wind_speed_500hPa'),get('wind_direction_500hPa'));
 if(!lower||!upper)return null;
 return {at,cape,shear850500:Math.hypot(upper.u-lower.u,upper.v-lower.v)};
}
export function forecastPoint(data,point,now){
 const checked=normalizeHail(data,point,now);if(!checked)return null;
 const start=Math.ceil(now/HOUR)*HOUR,end=start+6*HOUR;
 const hours=checked.rows.filter(r=>r.time>=start&&r.time<end),validHours=hours.filter(r=>r.code!==null).length;
 const signals=hours.filter(r=>[95,96,99].includes(r.code)).map(r=>({at:r.time,code:r.code}));
 const available=Object.entries(POTENTIAL_FIELDS).every(([field,unit])=>data.hourly_units[field]===unit&&
  Array.isArray(data.hourly[field])&&data.hourly[field].length===data.hourly.time.length);
 const profiles=available?hours.map(r=>environment(data,r.time)).filter(Boolean):[];
 if(!validHours&&!profiles.length)return null;
 const potential=profiles.filter(p=>p.cape>=POTENTIAL_LIMITS.cape&&p.shear850500>=POTENTIAL_LIMITS.shear850500)
  .map(p=>({...p,cape:Math.round(p.cape),shear850500:Math.round(p.shear850500*10)/10}));
 return {...point,validHours,signals,environmentHours:profiles.length,potential};
}
async function forecastBatch(points,now,fetcher,model){
 const data=await boundedJSON(forecastUrl(points,model),fetcher),rows=Array.isArray(data)?data:[data];
 if(rows.length!==points.length)throw Error('batch size');
 return points.map((point,i)=>forecastPoint(rows[i],point,now)).filter(Boolean);
}
// Two deterministic models are compared, not treated as a calibrated probability ensemble.
export function combineForecast(point,byModel){
 const available=MODELS.filter(model=>byModel[model]);
 if(!available.length)return null;
 const byHour=new Map();
 for(const model of available)for(const s of byModel[model].signals){
  const h=byHour.get(s.at)||{at:s.at,stormModels:[],hailModels:[]};
  h.stormModels.push(model);if(s.code===96||s.code===99)h.hailModels.push(model);byHour.set(s.at,h);
 }
 const signals=[...byHour.values()].sort((a,b)=>a.at-b.at).map(h=>({
  ...h,code:h.hailModels.length?96:95,
  agreement:(h.hailModels.length?h.hailModels:h.stormModels).length===MODELS.length?'both':'single'
 }));
 const profilesByHour=new Map();
 for(const model of available)for(const item of byModel[model].potential||[]){
  const profiles=profilesByHour.get(item.at)||[];
  profiles.push({model,cape:item.cape,shear850500:item.shear850500});
  profilesByHour.set(item.at,profiles);
 }
 const potential=[...profilesByHour].sort(([a],[b])=>a-b).map(([at,profiles])=>({at,profiles}));
 return {...point,validHours:Math.max(...available.map(m=>byModel[m].validHours)),models:available,signals,potential,
  environmentHours:Math.max(...available.map(m=>byModel[m].environmentHours||0))};
}
export async function scanForecast(now,fetcher=fetch){
 const jobs=[];for(let i=0;i<POINTS.length;i+=16)jobs.push(POINTS.slice(i,i+16));
 const byModel={};
 // Serial model groups and groups of four bound simultaneous outbound requests.
 for(const model of MODELS){
  const rows=[];
  for(let i=0;i<jobs.length;i+=4){
   const results=await Promise.allSettled(jobs.slice(i,i+4).map(batch=>forecastBatch(batch,now,fetcher,model)));
   rows.push(...results.flatMap(r=>r.status==='fulfilled'?r.value:[]));
  }
  byModel[model]=new Map(rows.map(p=>[p.id,p]));
 }
 const samples=POINTS.map(p=>combineForecast(p,Object.fromEntries(MODELS.map(m=>[m,byModel[m].get(p.id)])))).filter(Boolean);
 const complete=samples.filter(p=>p.models.length===MODELS.length).length;
 const validFrom=Math.ceil(now/HOUR)*HOUR;
 return {at:now,validFrom,validUntil:validFrom+6*HOUR,source:FORECAST_SOURCE,
  status:complete===POINTS.length?'sampled':samples.length?'partial':'unavailable',total:POINTS.length,
  valid:samples.length,complete,environmentValid:samples.filter(p=>p.environmentHours>0).length,
  potentialCriteria:POTENTIAL_LIMITS,modelCoverage:Object.fromEntries(MODELS.map(m=>[m,byModel[m].size])),samples};
}
export async function scanRadar(now,fetcher=fetch){
 const pairs=new Map(),regions=[];
 for(let i=0;i<BOXES.length;i+=4){
  const boxes=BOXES.slice(i,i+4);
  const results=await Promise.allSettled(boxes.map(b=>discover(b,{now,fetcher})));
  for(let j=0;j<results.length;j++){
   const r=results[j],bounds=boxes[j];
   if(r.status!=='fulfilled'){regions.push({bounds,status:'unavailable'});continue;}
   const d=r.value;regions.push({bounds,status:d.partial?'partial':'queried',radars:d.radars.length});
   for(const radar of d.radars){const pair=selectTrackingPair(radar.frames,now);
    if(!pair||pair.product!=='cappi3km')continue;
    const item={radar:radar.radar,owner:radar.owner,bounds:pair.current.bounds,at:pair.current.time,previousAt:pair.previous.time,kind:'radar_pair'};
    const key=item.owner+'|'+item.radar;if(!pairs.has(key)||pairs.get(key).at<item.at)pairs.set(key,item);
   }
  }
 }
 const successful=regions.filter(r=>r.status!=='unavailable').length;
 return {at:now,source:'INPE / CAPPI',status:successful===BOXES.length&&!regions.some(r=>r.status==='partial')?'queried':successful?'partial':'unavailable',regions,pairs:[...pairs.values()].slice(0,100)};
}
const empty=(now)=>({policy:POLICY,at:now,forecast:{at:0,status:'unavailable',total:POINTS.length,valid:0,samples:[],complete:0,modelCoverage:Object.fromEntries(MODELS.map(m=>[m,0])),source:FORECAST_SOURCE},radar:{at:0,status:'unavailable',pairs:[],regions:[],source:'INPE / CAPPI'},tracking:'catalogue-only',officialAlert:false});
export async function handleNationalWeather(request,env){
 if(!validRequest(request))return json({error:'invalid-request'},400);
 if(!env?.EARTHQUAKE_ALERTS)return json(empty(Date.now()),503);
 try{return await env.EARTHQUAKE_ALERTS.get(env.EARTHQUAKE_ALERTS.idFromName('national-weather-monitor-v1')).fetch(request);}
 catch{return json(empty(Date.now()),503);}
}
export async function handleNationalWeatherInObject(request,storage,{now=Date.now(),fetcher=fetch}={}){
 if(!validRequest(request))return json({error:'invalid-request'},400);
 if(typeof storage?.transaction!=='function')return json(empty(now),503);
 const key='snapshot:v3',leaseKey='lease:v3',intervals={forecast:FORECAST_INTERVAL,radar:RADAR_INTERVAL};
 try{
  const reservation=await storage.transaction(async tx=>{
   const saved=await tx.get(key)||{},lease=await tx.get(leaseKey)||{};
   const due=Object.keys(intervals).filter(k=>{
    const last=saved[k],interval=last?.status==='unavailable'?RETRY_INTERVAL[k]:intervals[k];
    return !(lease[k]>now)&&(!last||now-last.at>=interval);
   });
   if(due.length)await tx.put(leaseKey,{...lease,...Object.fromEntries(due.map(k=>[k,now+SCAN_LEASE]))});
   return {saved,due};
  });
  const snapshot={...reservation.saved};
  // Serial groups keep concurrent outbound connections bounded, even during first load.
  for(const k of reservation.due){try{snapshot[k]=await (k==='forecast'?scanForecast(now,fetcher):scanRadar(now,fetcher));}catch{snapshot[k]={...empty(now)[k],at:now};}
   await storage.transaction(async tx=>{const current=await tx.get(key)||{};if(!current[k]||current[k].at<=snapshot[k].at)await tx.put(key,{...current,[k]:snapshot[k]});});
  }
  const data={...empty(now),...snapshot};
  // Never promote expired metadata or model runs as current.
  if(!data.forecast.at||now-data.forecast.at>FORECAST_INTERVAL*2||data.forecast.validUntil<=now)data.forecast=empty(now).forecast;
  if(!data.radar.at||now-data.radar.at>90*60000)data.radar=empty(now).radar;
  else data.radar={...data.radar,pairs:data.radar.pairs.filter(p=>p.at<=now&&now-p.at<=90*60000)};
  data.forecast={...data.forecast,samples:data.forecast.samples.map(p=>({...p,
   signals:p.signals.filter(x=>x.at+HOUR>now),potential:p.potential.filter(x=>x.at+HOUR>now)}))};
  return json(data);
 }catch{return json(empty(now),503);}
}
