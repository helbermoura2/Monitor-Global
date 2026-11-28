import {normalizeRainGauges} from '../android-mobile/app/src/main/assets/phone-rain-gauges.mjs';
import {handleMobilePluviometers} from '../weather-observations-worker.mjs';
import {parseCemadenPayload,MAX_CEMADEN_BYTES} from './cemaden-data-envelope.mjs';
import {writeFile,mkdir} from 'node:fs/promises';
import {handleWeatherObservations} from '../weather-observations-worker.mjs';
import {normalizeInmetCatalog,normalizeMetar,stationFeatures} from '../android-mobile/app/src/main/assets/phone-stations-model.mjs';
// Read-only stage 4 survey. No credentials, challenge bypass, proxy deployment or publication.
const now=Date.now(),today=new Date(now).toISOString().slice(0,10),yesterday=new Date(now-86400000).toISOString().slice(0,10);
const emit=x=>console.log(JSON.stringify(x));
async function get(label,url,max=4*1024*1024,parser=JSON.parse){
 try{
  const r=await fetch(url,{signal:AbortSignal.timeout(25000),redirect:'error',headers:{'User-Agent':'ArgosOrbis-station-diagnostic/1.0','Accept':'application/json','Origin':'https://appassets.androidplatform.net'}});
  const info={label,status:r.status,cors:r.headers.get('access-control-allow-origin'),corp:r.headers.get('cross-origin-resource-policy'),type:r.headers.get('content-type')};
  if(!r.ok||r.status===204||!r.body){emit(info);return null;}
  if(Number(r.headers.get('content-length'))>max){emit({...info,error:'response exceeds budget'});return null;}
  const reader=r.body.getReader(),parts=[];let n=0;
  try{for(;;){const {done,value}=await reader.read();if(done)break;n+=value.byteLength;if(n>max){await reader.cancel();throw Error('response exceeds budget');}parts.push(value);}}finally{reader.releaseLock();}
  const bytes=new Uint8Array(n);let offset=0;for(const p of parts){bytes.set(p,offset);offset+=p.length;}
  let data;const body=new TextDecoder().decode(bytes);try{data=parser(body);}catch(e){emit({...info,bytes:n,error:String(e.message).slice(0,160),prefix:body.slice(0,100),suffix:body.slice(-60)});return null;}
  const rows=Array.isArray(data)?data:Array.isArray(data?.features)?data.features:Array.isArray(data?.data)?data.data:null;
  emit({...info,bytes:n,rows:rows?.length??null,rootKeys:Object.keys(data??{}).slice(0,30),first:rows?.[0]??null});
  return data;
 }catch(e){emit({label,error:String(e.message).slice(0,200)});return null;}
}
const root='/tmp/argos-mobile-stations';await mkdir(root,{recursive:true});
const stations=await get('INMET automatic catalog candidate','https://apitempo.inmet.gov.br/estacoes/T');
const conventional=await get('INMET conventional catalog candidate','https://apitempo.inmet.gov.br/estacoes/M');
for(const [type,data] of [['T',stations],['M',conventional]])if(Array.isArray(data)){
 await writeFile(root+'/inmet-'+type+'.json',JSON.stringify(data));
 const normalized=normalizeInmetCatalog(data,type);
 emit({label:'INMET normalized catalog',type,operating:normalized.length,byRegion:Object.fromEntries(['N','NE','CO','SE','S'].map(r=>[r,normalized.filter(x=>x.region===r).length])),observations:0});
}
await get('INMET observed station A701 candidate','https://apitempo.inmet.gov.br/estacao/'+yesterday+'/'+today+'/A701');
const regions={N:['SBEG','SBBE','SBPV','SBRB','SBMQ','SBBV','SBPJ'],NE:['SBSV','SBRF','SBFZ','SBNT','SBSL','SBJP','SBMO','SBTE','SBAR'],CO:['SBBR','SBGO','SBCY','SBCG'],SE:['SBSP','SBGR','SBMT','SBGL','SBRJ','SBCF','SBVT'],S:['SBCT','SBFL','SBPA']};
const ids=Object.values(regions).flat(),url='https://aviationweather.gov/api/data/metar?ids='+ids.join(',')+'&format=json';
const metars=await get('AWC METAR national sample',url);
if(Array.isArray(metars)){
 const response=await handleWeatherObservations(new URL('https://black-sky-9ba0.terrestre.workers.dev/metar-observed?ids='+ids.join(',')+'&format=mobile-v1'),async()=>Response.json(metars));
 if(!response.ok)throw Error('Mobile METAR handler rejected real source fixture');
 const mobile=await response.json();
 await writeFile(root+'/metar.json',JSON.stringify({at:now,body:mobile}));
 const normalized=normalizeMetar(mobile.reports,now);
 emit({label:'METAR normalized observations',count:normalized.length,withTemperature:normalized.filter(x=>x.measurements.temperatureC!==null).length,withWind:normalized.filter(x=>x.measurements.windKmh!==null).length,withPressure:normalized.filter(x=>x.measurements.pressureSeaLevelHpa!==null).length,withRain:normalized.filter(x=>x.measurements.precipitationMm!==null).length,geojson:stationFeatures(normalized,[-75,-35,-28,6]).features.length});
 const usable=metars.filter(x=>ids.includes(x.icaoId)&&Number.isFinite(x.lat)&&Number.isFinite(x.lon)&&Number.isFinite(x.obsTime)&&x.obsTime*1000<=now+60000&&now-x.obsTime*1000<=2*3600000);
 emit({label:'AWC recent coverage',byRegion:Object.fromEntries(Object.entries(regions).map(([r,codes])=>[r,usable.filter(x=>codes.includes(x.icaoId)).length])),recent:usable.length,requested:ids.length,fields:[...new Set(usable.flatMap(Object.keys))].sort()});
}
const deployed=await get('Existing Worker mobile METAR contract','https://black-sky-9ba0.terrestre.workers.dev/metar-observed?ids='+ids.join(',')+'&format=mobile-v1');
emit({label:'Worker deployment compatibility',ready:deployed?.version==='mobile-v1',note:'Read-only probe; no deployment performed'});
let cemadenText;
const pluviometers=await get('Cemaden public map data-only JSONP','https://resources.cemaden.gov.br/dados/311_24.json',MAX_CEMADEN_BYTES,text=>{cemadenText=text;return parseCemadenPayload(text);});
if(pluviometers){
 const at=Date.now(),gauges=normalizeRainGauges(pluviometers,at);
 const relay=await handleMobilePluviometers(new URL('https://black-sky-9ba0.terrestre.workers.dev/mobile-pluviometers'),async()=>new Response(cemadenText,{headers:{'Content-Type':'application/json'}}));
 if(!relay.ok)throw Error('CEMADEN relay rejected real data');
 const raw=await relay.text();await writeFile(root+'/cemaden.json',JSON.stringify({at,raw}));
 emit({label:'CEMADEN normalized',count:gauges.items.length,available:gauges.items.filter(x=>x.rain24Mm!==null).length,missing:gauges.items.filter(x=>x.rain24Mm===null).length,zero:gauges.items.filter(x=>x.rain24Mm===0).length,positive:gauges.items.filter(x=>x.rain24Mm>0).length,individualTimestamp:false,ageMinutes:(at-gauges.snapshotAt)/60000,geojson:stationFeatures(gauges.items,[-75,-35,-28,6]).features.length});
 const rows=pluviometers.estacao;
 const keys=[...new Set(rows.slice(0,300).filter(x=>x&&typeof x==='object').flatMap(Object.keys))].sort();
 const pick=rows.filter(x=>x&&typeof x==='object').slice(0,3);
 const summary=Object.fromEntries(keys.map(key=>{
  const values=rows.map(x=>x?.[key]),nonnull=values.filter(v=>v!==null&&v!==undefined&&v!=='');
  return [key,{present:nonnull.length,types:[...new Set(nonnull.slice(0,300).map(v=>typeof v))],examples:nonnull.slice(0,3)}];
 }));
 emit({label:'Cemaden JSONP schema',updated:pluviometers.atualizado,stations:rows.length,keys,first:pick,summary});
 await writeFile(root+'/cemaden-schema-sample.json',JSON.stringify({updated:pluviometers.atualizado,keys,first:pick,summary}));
}
const alternative=await get('INMET national hourly candidate','https://apitempo.inmet.gov.br/estacao/dados/'+today,4*1024*1024);
if(Array.isArray(alternative))emit({label:'INMET hourly schema candidate',rows:alternative.length,keys:Object.keys(alternative[0]||{}),first:alternative[0]||null});
const ped=await get('Cemaden official PED contract','https://sws.cemaden.gov.br/PED/api/ui/swagger.json');
if(ped?.paths)emit({label:'Cemaden PED access requirements',paths:Object.entries(ped.paths).slice(0,30).map(([path,methods])=>({path,token:Object.values(methods).some(m=>m?.parameters?.some(p=>p.name==='token'))}))});
emit({status:'research_only',productionReady:false,note:'No assumed license, field units, observation time, authentication or CORS. Empty/missing data is not zero rain.'});
