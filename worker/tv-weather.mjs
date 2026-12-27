// Fixed Liberdade point. Primary source: Open-Meteo current observation
// (15-minute model nowcast, America/Sao_Paulo). The protected Rainbow hourly
// collector is only a fallback: on 2026-12-26 22:00 it showed 25°C/66%/11km/h
// while Open-Meteo/MET/weather.com were 29-32°C, so it must not lead.
import {handleRainbowProducts} from '../rainbow-products-worker.mjs';
export const TV_WEATHER_POLICY='liberdade-current-weather-v2';
const LAT=-23.555,LNG=-46.635;
const COND={0:'Céu limpo',1:'Predominantemente limpo',2:'Parcialmente nublado',3:'Nublado',45:'Névoa',48:'Névoa',51:'Garoa leve',53:'Garoa',55:'Garoa forte',61:'Chuva leve',63:'Chuva',65:'Chuva forte',80:'Pancadas leves',81:'Pancadas de chuva',82:'Pancadas fortes',95:'Trovoada',96:'Trovoada com granizo',99:'Trovoada com granizo'};
async function openMeteo(now,fetchFn){
 const url=`https://api.open-meteo.com/v1/forecast?latitude=${LAT}&longitude=${LNG}&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m,wind_gusts_10m&timezone=America%2FSao_Paulo`;
 const r=await fetchFn(url); if(!r.ok)throw Error('open-meteo');
 const d=await r.json(),c=d.current; if(!c||!Number.isFinite(c.temperature_2m))throw Error('open-meteo');
 const at=Date.parse(c.time+':00-03:00'); if(!Number.isFinite(at)||at>now+900000||now-at>3600000)throw Error('stale');
 return {version:'tv-weather-v1',area:'liberdade',ok:true,source:'Open-Meteo',loc:{lat:LAT,lng:LNG},at,generatedAt:now,expiresAt:Math.min(now+900000,at+1800000),current:{start:at,temperature:c.temperature_2m,feels:Number.isFinite(c.apparent_temperature)?c.apparent_temperature:null,wind:Number.isFinite(c.wind_speed_10m)?c.wind_speed_10m:null,gust:Number.isFinite(c.wind_gusts_10m)?c.wind_gusts_10m:null,humidity:Number.isFinite(c.relative_humidity_2m)?c.relative_humidity_2m:null,condition:COND[c.weather_code]??null}};
}
async function rainbow(now,read,env){
 const r=await read(new Request(`https://internal/rain-weather?lat=${LAT}&lng=${LNG}`),env),d=await r.json();
 const current=d.hourly?.find(p=>Number.isFinite(p.start)&&p.start<=now&&p.start+3600000>now);
 if(!d.ok||d.loc?.lat!==LAT||d.loc?.lng!==LNG||!Number.isFinite(d.at)||d.at>now+60000||!Number.isFinite(d.generatedAt)||d.generatedAt>now+60000||now-d.generatedAt>5400000||!Number.isFinite(d.expiresAt)||d.expiresAt<=now||!current||!Number.isFinite(current.temperature))throw Error('weather');
 return {version:'tv-weather-v1',area:'liberdade',ok:true,source:'Rainbow Weather',loc:d.loc,at:d.at,generatedAt:d.generatedAt,expiresAt:Math.min(d.expiresAt,current.start+3600000,d.generatedAt+5400000),current:{start:current.start,temperature:current.temperature,feels:current.feels??null,wind:current.wind??null,gust:current.gust??null,humidity:current.humidity??null,condition:typeof current.condition==='string'?current.condition.slice(0,60):null}};
}
export function createTvWeather({read=handleRainbowProducts,fetchFn=fetch,clock=Date.now,cache=()=>globalThis.caches?.default}={}){
 let last,job;const key=new Request('https://black-sky-9ba0.terrestre.workers.dev/__tv-weather-liberdade-v2');
 return async function handle(request,env){
  const headers={'Access-Control-Allow-Origin':'*','Content-Type':'application/json'};if(!['GET','HEAD'].includes(request.method))return new Response(null,{status:405,headers:{...headers,Allow:'GET, HEAD'}});
  const now=clock();let entry=last;
  if(!entry||entry.until<=now)try{const hit=await cache()?.match(key);if(hit){const d=await hit.json();if(d.until>now&&d.until<=now+3600000)entry=d;}}catch{}
  if(!entry||entry.until<=now){if(!job)job=(async()=>{let body;
   try{body=await openMeteo(now,fetchFn);}catch{try{body=await rainbow(now,read,env);}catch{body={version:'tv-weather-v1',area:'liberdade',ok:false,detail:'Temperatura atual indisponível para a Liberdade.'};}}
   const value={body,until:body.ok?body.expiresAt:now+300000};last=value;try{await cache()?.put(key,Response.json(value,{headers:{'Cache-Control':'public, max-age='+Math.max(1,Math.floor((value.until-now)/1000))}}));}catch{}return value;
  })().finally(()=>job=null);entry=await job;}
  last=entry;return new Response(request.method==='HEAD'?null:JSON.stringify(entry.body),{headers:{...headers,'Cache-Control':'public, max-age='+Math.max(0,Math.floor((entry.until-clock())/1000))}});
 };
}
export const handleTvWeather=createTvWeather();
