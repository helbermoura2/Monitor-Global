// Fixed Liberdade point. Primary source: Open-Meteo current observation
// (15-minute model nowcast, America/Sao_Paulo). The protected Rainbow hourly
// collector is only a fallback: on 2026-12-26 22:00 it showed 25°C/66%/11km/h
// while Open-Meteo/MET/weather.com were 29-32°C, so it must not lead.
import {handleRainbowProducts} from '../rainbow-products-worker.mjs';
export const TV_WEATHER_POLICY='liberdade-current-weather-v4';
const LAT=-23.555,LNG=-46.635;
// Condition is a key, not a label: every consumer (TV core WeatherForecast,
// weather briefing, mobile notices) maps these English keys to Portuguese.
// Sending a Portuguese label here made the tarja show "Condição indisponível"
// all day on 2026-12-27, even though temperature/feels/humidity were right.
const COND={0:'Clear',1:'MostlyClear',2:'PartlyCloudy',3:'Cloudy',45:'Foggy',48:'Foggy',51:'Drizzle',53:'Drizzle',55:'Drizzle',56:'Drizzle',57:'Drizzle',61:'Rain',63:'Rain',65:'HeavyRain',66:'Rain',67:'Rain',71:'Snow',73:'Snow',75:'HeavySnow',77:'Snow',80:'Rain',81:'Rain',82:'HeavyRain',85:'Snow',86:'HeavySnow',95:'Thunderstorms',96:'Thunderstorms',99:'Thunderstorms'};
// Precise sensation, same pattern as the mobile climate card
// (PhoneClimateForecast.preciseFeels/withMetFeels): never the Open-Meteo
// apparent_temperature, which adds a solar-radiation term on top of humidity
// and inflated the Liberdade tarja to 31°C/feels 37°C at 48% humidity and
// 3 km/h wind at midday on 2026-12-28 (live /tv-weather: 30.9°C/feels
// 37.2°C, while MET Norway apparent was 32.7°C). The displayed value comes
// from MET Norway Locationforecast apparent_air_temperature, applied as its
// delta over its own air temperature so it stays consistent with the
// displayed temperature. Without MET, the fallback is the standard shade
// indices from the displayed readings: NWS heat index (Rothfusz) for heat,
// Environment Canada wind chill for cold, air temperature in between.
// 31°C/48%/3 km/h therefore reads about 32°C, never 37°C.
export function preciseFeels(temperature,humidity,wind){
 if(!Number.isFinite(temperature))return null;
 if(temperature<=10&&Number.isFinite(wind)&&wind>4.8){
  const v=Math.pow(wind,0.16);
  return 13.12+0.6215*temperature-11.37*v+0.3965*temperature*v;
 }
 if(!Number.isFinite(humidity))return temperature;
 const t=temperature*9/5+32,rh=Math.max(0,Math.min(100,humidity));
 const simple=0.5*(t+61+(t-68)*1.2+rh*0.094);
 let heat=(simple+t)/2;
 if(heat>=80){
  heat=-42.379+2.04901523*t+10.14333127*rh-0.22475541*t*rh
   -0.00683783*t*t-0.05481717*rh*rh+0.00122874*t*t*rh
   +0.00085282*t*rh*rh-0.00000199*t*t*rh*rh;
  if(rh<13&&t<=112)heat-=((13-rh)/4)*Math.sqrt((17-Math.abs(t-95))/17);
  else if(rh>85&&t<=87)heat+=((rh-85)/10)*((87-t)/5);
 }
 return Math.max(temperature,(heat-32)*5/9);
}
const round1=value=>Number.isFinite(value)?Math.round(value*10)/10:null;
// MET Norway is free, keyless and global; its terms require an identifying
// User-Agent and attribution (CC BY 4.0), carried in feelsSource.
// Coordinates are rounded to four decimals.
async function metFeelsDelta(at,fetchFn){
 const url=`https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=${LAT.toFixed(4)}&lon=${LNG.toFixed(4)}`;
 const r=await fetchFn(url,{headers:{'User-Agent':'ArgosOrbis/1.0 (+https://argosorbis.com.br)'}});
 if(!r.ok)throw Error('met-norway');
 const d=await r.json(),series=d?.properties?.timeseries;
 if(!Array.isArray(series))throw Error('met-norway');
 let best=null,bestDistance=Infinity;
 for(const entry of series){
  const entryAt=Date.parse(entry?.time),details=entry?.data?.instant?.details;
  const air=details?.air_temperature,apparent=details?.apparent_air_temperature;
  if(!Number.isFinite(entryAt)||!Number.isFinite(air)||!Number.isFinite(apparent))continue;
  const distance=Math.abs(entryAt-at);
  if(distance<bestDistance){bestDistance=distance;best=apparent-air;}
 }
 if(best===null||bestDistance>90*60000||Math.abs(best)>20)throw Error('met-norway');
 return best;
}
async function feelsFor(temperature,humidity,wind,at,fetchFn){
 try{
  const feels=temperature+await metFeelsDelta(at,fetchFn);
  if(Number.isFinite(feels)&&feels>=-90&&feels<=75)return {feels:round1(feels),feelsSource:'MET Norway'};
 }catch{}
 return {feels:round1(preciseFeels(temperature,humidity,wind)),feelsSource:'precise-index'};
}
async function openMeteo(now,fetchFn){
 const url=`https://api.open-meteo.com/v1/forecast?latitude=${LAT}&longitude=${LNG}&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m,wind_gusts_10m&timezone=America%2FSao_Paulo`;
 const r=await fetchFn(url); if(!r.ok)throw Error('open-meteo');
 const d=await r.json(),c=d.current; if(!c||!Number.isFinite(c.temperature_2m))throw Error('open-meteo');
 const at=Date.parse(c.time+':00-03:00'); if(!Number.isFinite(at)||at>now+900000||now-at>3600000)throw Error('stale');
 const humidity=Number.isFinite(c.relative_humidity_2m)?c.relative_humidity_2m:null;
 const wind=Number.isFinite(c.wind_speed_10m)?c.wind_speed_10m:null;
 const {feels,feelsSource}=await feelsFor(c.temperature_2m,humidity,wind,at,fetchFn);
 return {version:'tv-weather-v1',area:'liberdade',ok:true,source:'Open-Meteo',loc:{lat:LAT,lng:LNG},at,generatedAt:now,expiresAt:Math.min(now+900000,at+1800000),current:{start:at,temperature:c.temperature_2m,feels,feelsSource,wind,gust:Number.isFinite(c.wind_gusts_10m)?c.wind_gusts_10m:null,humidity,condition:COND[c.weather_code]??null}};
}
async function rainbow(now,read,env,fetchFn){
 const r=await read(new Request(`https://internal/rain-weather?lat=${LAT}&lng=${LNG}`),env),d=await r.json();
 const current=d.hourly?.find(p=>Number.isFinite(p.start)&&p.start<=now&&p.start+3600000>now);
 if(!d.ok||d.loc?.lat!==LAT||d.loc?.lng!==LNG||!Number.isFinite(d.at)||d.at>now+60000||!Number.isFinite(d.generatedAt)||d.generatedAt>now+60000||now-d.generatedAt>5400000||!Number.isFinite(d.expiresAt)||d.expiresAt<=now||!current||!Number.isFinite(current.temperature))throw Error('weather');
 // The provider feels-like is not trusted either: same precise pattern, so
 // the fallback can never bring back the inflated sensation.
 const {feels,feelsSource}=await feelsFor(current.temperature,current.humidity??null,current.wind??null,current.start,fetchFn);
 return {version:'tv-weather-v1',area:'liberdade',ok:true,source:'Rainbow Weather',loc:d.loc,at:d.at,generatedAt:d.generatedAt,expiresAt:Math.min(d.expiresAt,current.start+3600000,d.generatedAt+5400000),current:{start:current.start,temperature:current.temperature,feels,feelsSource,wind:current.wind??null,gust:current.gust??null,humidity:current.humidity??null,condition:typeof current.condition==='string'?current.condition.slice(0,60):null}};
}
export function createTvWeather({read=handleRainbowProducts,fetchFn=fetch,clock=Date.now,cache=()=>globalThis.caches?.default}={}){
 let last,job;const key=new Request('https://black-sky-9ba0.terrestre.workers.dev/__tv-weather-liberdade-v4');
 return async function handle(request,env){
  const headers={'Access-Control-Allow-Origin':'*','Content-Type':'application/json'};if(!['GET','HEAD'].includes(request.method))return new Response(null,{status:405,headers:{...headers,Allow:'GET, HEAD'}});
  const now=clock();let entry=last;
  if(!entry||entry.until<=now)try{const hit=await cache()?.match(key);if(hit){const d=await hit.json();if(d.until>now&&d.until<=now+3600000)entry=d;}}catch{}
  if(!entry||entry.until<=now){if(!job)job=(async()=>{let body;
   try{body=await openMeteo(now,fetchFn);}catch{try{body=await rainbow(now,read,env,fetchFn);}catch{body={version:'tv-weather-v1',area:'liberdade',ok:false,detail:'Temperatura atual indisponível para a Liberdade.'};}}
   const value={body,until:body.ok?body.expiresAt:now+300000};last=value;try{await cache()?.put(key,Response.json(value,{headers:{'Cache-Control':'public, max-age='+Math.max(1,Math.floor((value.until-now)/1000))}}));}catch{}return value;
  })().finally(()=>job=null);entry=await job;}
  last=entry;return new Response(request.method==='HEAD'?null:JSON.stringify(entry.body),{headers:{...headers,'Cache-Control':'public, max-age='+Math.max(0,Math.floor((entry.until-clock())/1000))}});
 };
}
export const handleTvWeather=createTvWeather();
