import {writeFile,mkdir} from 'node:fs/promises';
import {normalizeSurface,normalizeEnsemble,compareSurface,normalizeProfile} from '../android-mobile/app/src/main/assets/phone-models-advanced.mjs';
// Stage 5 research only; bounded, non-commercial evaluation of public Open-Meteo APIs.
// Forecast valid times are not model initialization times. Never label this data observations.
const places=[{region:'N',city:'Manaus',lat:-3.119,lon:-60.022},{region:'NE',city:'Recife',lat:-8.0476,lon:-34.877},{region:'CO',city:'Brasília',lat:-15.794,lon:-47.882},{region:'SE',city:'São Paulo',lat:-23.55,lon:-46.633},{region:'S',city:'Porto Alegre',lat:-30.0346,lon:-51.2177}];
const now=Date.now(),max=2*1024*1024;
const emit=o=>console.log(JSON.stringify(o));
const coordinates=ps=>({latitude:ps.map(p=>p.lat).join(','),longitude:ps.map(p=>p.lon).join(',')});
async function query(label,host,path,ps,model,hourly,extra={}){
 const url=new URL(path,host);
 url.search=new URLSearchParams({...coordinates(ps),models:model,hourly:hourly.join(','),timezone:'GMT',timeformat:'unixtime',temperature_unit:'celsius',wind_speed_unit:'kmh',precipitation_unit:'mm',forecast_days:'2',...extra}).toString();
 try{
  const r=await fetch(url,{signal:AbortSignal.timeout(25000),redirect:'error',headers:{Accept:'application/json',Origin:'https://appassets.androidplatform.net','User-Agent':'ArgosOrbis-model-diagnostic/1.0'}});
  const status={label,model,status:r.status,cors:r.headers.get('access-control-allow-origin'),type:r.headers.get('content-type')};
  if(!r.ok||!r.body){emit({...status,detail:(await r.text()).slice(0,400)});return null;}
  if(Number(r.headers.get('content-length')||0)>max)throw Error('Response too large');
  const reader=r.body.getReader(),parts=[];let size=0;
  try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>max){await reader.cancel();throw Error('Response too large');}parts.push(value);}}finally{reader.releaseLock();}
  const bytes=new Uint8Array(size);let off=0;for(const p of parts){bytes.set(p,off);off+=p.length;}
  const parsed=JSON.parse(new TextDecoder().decode(bytes)),rows=Array.isArray(parsed)?parsed:[parsed];
  if(rows.length!==ps.length)throw Error('Unexpected location count');
  const results=rows.map((row,i)=>{
   const time=row?.hourly?.time;
   if(!Array.isArray(time)||time.length<12||time.length>72||row.utc_offset_seconds!==0||!time.every((t,j)=>Number.isSafeInteger(t)&&(j===0||t-time[j-1]===3600)))throw Error('Unexpected forecast axis');
   if(!Number.isFinite(row.latitude)||!Number.isFinite(row.longitude)||Math.abs(row.latitude-ps[i].lat)>.75||Math.abs(row.longitude-ps[i].lon)>.75)throw Error('Unexpected grid coordinates');
   const future=time.map((t,j)=>t*1000>=now?j:-1).filter(j=>j>=0);
   const fields=Object.fromEntries(Object.entries(row.hourly).filter(([k])=>k!=='time').map(([k,v])=>[k,{unit:row.hourly_units?.[k],valid:Array.isArray(v)&&v.length===time.length?future.filter(j=>Number.isFinite(v[j])).length:0,first:Array.isArray(v)&&Number.isFinite(v[future[0]])?v[future[0]]:null}]));
   return {city:ps[i].city,region:ps[i].region,lat:row.latitude,lon:row.longitude,elevation:row.elevation,validFrom:new Date(time[future[0]]*1000).toISOString(),validTo:new Date(time.at(-1)*1000).toISOString(),futureHours:future.length,fields};
  });
  emit({...status,bytes:size,locations:results});return rows;
 }catch(e){emit({label,model,error:String(e.message).slice(0,240)});return null;}
}
const forecast='https://api.open-meteo.com',surface=['temperature_2m','precipitation','wind_speed_10m','wind_gusts_10m','surface_pressure','cape'];
const root='/tmp/argos-mobile-models';await mkdir(root,{recursive:true});const datasets=[];
for(const model of ['gfs_seamless','ecmwf_ifs025','icon_global']){
 const rows=await query('national surface forecast',forecast,'/v1/forecast',places,model,surface);
 if(rows){datasets.push({model,rows});await writeFile(root+'/'+model+'.json',JSON.stringify({now,places,rows}));}
}
for(let i=0;i<places.length;i++){
 const sets=datasets.map(d=>normalizeSurface(d.rows[i],places[i],d.model,now));
 if(!sets.length)continue;
 const comparison=compareSurface(sets);
 emit({label:'normalized model comparison',region:places[i].region,models:sets.map(x=>x.model),hours:comparison.length,first:comparison[0],runAt:null});
}
const levels=[1000,925,850,700,500,300,250];
const profile=['surface_pressure','cape','convective_inhibition','lifted_index',...levels.flatMap(p=>['temperature','relative_humidity','wind_speed','wind_direction','geopotential_height'].map(v=>v+'_'+p+'hPa'))];
const profiles=await query('GFS vertical forecast profile',forecast,'/v1/forecast',places,'gfs_seamless',profile);
if(profiles){
 await writeFile(root+'/profiles.json',JSON.stringify({now,places,rows:profiles}));
 for(let i=0;i<profiles.length;i++){const p=normalizeProfile(profiles[i],places[i],now);emit({label:'normalized vertical forecast',region:places[i].region,first:p.rows[0],forecastNotSounding:true,runAt:null});}
 for(let i=0;i<profiles.length;i++){
  const row=profiles[i],h=row.hourly,j=h.time.findIndex(t=>t*1000>=now),surface=h.surface_pressure?.[j];
  const usable=levels.filter(p=>Number.isFinite(surface)&&p<=surface&&['temperature','relative_humidity','wind_speed','wind_direction','geopotential_height'].every(v=>Number.isFinite(h[v+'_'+p+'hPa']?.[j])));
  emit({label:'vertical usable levels',region:places[i].region,city:places[i].city,surfacePressure:surface??null,levels:usable,excludedBelowSurface:levels.filter(p=>Number.isFinite(surface)&&p>surface),forecastNotRadiosonde:true});
 }
}
const ensemble=await query('GEFS ensemble members','https://ensemble-api.open-meteo.com','/v1/ensemble',places,'gfs025',['precipitation','temperature_2m']);
if(ensemble){
 await writeFile(root+'/ensemble.json',JSON.stringify({now,places,rows:ensemble}));
 for(let i=0;i<ensemble.length;i++){const e=normalizeEnsemble(ensemble[i],places[i],now);emit({label:'normalized ensemble',region:places[i].region,first:e.rows[0],accumulation:e.accumulation,calibrated:e.calibrated});}
 for(let i=0;i<ensemble.length;i++){
  const row=ensemble[i],h=row.hourly,j=h.time.findIndex(t=>t*1000>=now);
  const members=Object.keys(h).filter(k=>/^precipitation(?:_member\d+)?$/.test(k));
  const valid=members.filter(k=>Array.isArray(h[k])&&Number.isFinite(h[k][j]));
  emit({label:'ensemble schema',region:places[i].region,memberKeys:members,validMembers:valid.length,precipitationUnit:row.hourly_units?.precipitation??null,forecastValidTime:h.time[j],modelRunTime:null,calibration:false});
 }
}
emit({status:'research_only',requests:5,productionReady:false,note:'No model run time inferred from generationtime_ms; no forecast skill, radar-like grid, hazard probability or official alert inferred. Free endpoint restricted to eligible non-commercial use and weighted limits.'});
