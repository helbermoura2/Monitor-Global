// Point forecasts, UTC validity, exact units; no interpolation across models or missing data.
export const MODELS=Object.freeze({gfs_seamless:'GFS',ecmwf_ifs025:'ECMWF',icon_global:'ICON'});
export const HOUR=3600000;
export const SURFACE_FIELDS=Object.freeze({
 temperature_2m:['°C',-90,65],precipitation:['mm',0,500],wind_speed_10m:['km/h',0,350],
 wind_gusts_10m:['km/h',0,400],surface_pressure:['hPa',500,1100],cape:['J/kg',0,15000]
});
export const ENSEMBLE_FIELDS=['temperature_2m','precipitation'];
export const MEMBER_COUNT=31;
const valid=Number.isFinite;
export function forecastUrl(point,kind){
 if(!point||!valid(point.lat)||!valid(point.lon)||point.lat< -35||point.lat>6||point.lon< -75||point.lon> -28)throw Error('Ponto fora da área brasileira');
 if(kind!=='ensemble'&&!Object.hasOwn(MODELS,kind))throw Error('Modelo indisponível');
 const ensemble=kind==='ensemble';
 const q=new URLSearchParams({latitude:point.lat.toFixed(3),longitude:point.lon.toFixed(3),models:ensemble?'gfs025':kind,hourly:(ensemble?ENSEMBLE_FIELDS:Object.keys(SURFACE_FIELDS)).join(','),timezone:'GMT',timeformat:'unixtime',temperature_unit:'celsius',wind_speed_unit:'kmh',precipitation_unit:'mm',forecast_days:'2'});
 return (ensemble?'https://ensemble-api.open-meteo.com/v1/ensemble':'https://api.open-meteo.com/v1/forecast')+'?'+q.toString();
}
function axis(row,point,now){
 if(!row||!point||!valid(now)||!valid(point.lat)||!valid(point.lon)||!valid(row.latitude)||!valid(row.longitude)||Math.abs(row.latitude-point.lat)>.75||Math.abs(row.longitude-point.lon)>.75||row.utc_offset_seconds!==0)throw Error('Coordenadas ou fuso incompatíveis');
 const t=row.hourly?.time;
 if(!Array.isArray(t)||t.length<12||t.length>72||t.some((x,i)=>!Number.isSafeInteger(x)||x%3600!==0||i>0&&x-t[i-1]!==3600))throw Error('Eixo horário inválido');
 const times=t.map(s=>s*1000),first=times.findIndex(t=>t>=Math.ceil(now/HOUR)*HOUR+HOUR);
 if(first<1||times[first-1]<now||times[first]>now+2*HOUR||times.at(-1)>now+72*HOUR)throw Error('Janela futura incompleta');
 return {times,first,grid:{lat:row.latitude,lon:row.longitude,elevationM:valid(row.elevation)?row.elevation:null}};
}
function field(row,key,spec,length){
 if(row.hourly_units?.[key]!==spec[0]||!Array.isArray(row.hourly?.[key])||row.hourly[key].length!==length)return Array(length).fill(null);
 return row.hourly[key].map(x=>valid(x)&&x>=spec[1]&&x<=spec[2]?x:null);
}
export function normalizeSurface(row,point,model,now=Date.now()){
 if(!Object.hasOwn(MODELS,model))throw Error('Modelo inválido');
 const a=axis(row,point,now);
 const fields=Object.fromEntries(Object.entries(SURFACE_FIELDS).map(([k,s])=>[k,field(row,k,s,a.times.length)]));
 return {model,name:MODELS[model],grid:a.grid,queriedAt:now,runAt:null,rows:a.times.slice(a.first,a.first+24).map((time,i)=>({time,from:time-HOUR,values:Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,v[a.first+i]]))}))};
}
export function compareSurface(models){
 if(!Array.isArray(models)||models.length<1||models.length>3||new Set(models.map(m=>m.model)).size!==models.length||models.some(m=>!Object.hasOwn(MODELS,m.model)))throw Error('Modelos incompatíveis');
 const times=[...new Set(models.flatMap(m=>m.rows.map(r=>r.time)))].sort((a,b)=>a-b);
 return times.map(time=>({time,from:time-HOUR,models:Object.fromEntries(models.map(m=>[m.model,m.rows.find(r=>r.time===time)?.values??null]))}));
}
export function quantile(values,q){
 if(!Array.isArray(values)||!values.length||values.some(x=>!valid(x))||!valid(q)||q<0||q>1)return null;
 const sorted=[...values].sort((a,b)=>a-b),position=(sorted.length-1)*q,lo=Math.floor(position),hi=Math.ceil(position);
 return sorted[lo]+(sorted[hi]-sorted[lo])*(position-lo);
}
export function memberKeys(variable){
 if(!ENSEMBLE_FIELDS.includes(variable))throw Error('Variável não autorizada');
 return [variable,...Array.from({length:30},(_,i)=>variable+'_member'+String(i+1).padStart(2,'0'))];
}
export function summarizeMembers(values,threshold=null){
 const n=values.filter(valid).length;
 if(values.length!==MEMBER_COUNT||n!==MEMBER_COUNT)return {available:n,expected:MEMBER_COUNT,p10:null,p50:null,p90:null,min:null,max:null,exceedance:null};
 return {available:n,expected:MEMBER_COUNT,p10:quantile(values,.1),p50:quantile(values,.5),p90:quantile(values,.9),min:Math.min(...values),max:Math.max(...values),exceedance:threshold===null?null:{threshold,count:values.filter(x=>x>=threshold).length,fraction:values.filter(x=>x>=threshold).length/MEMBER_COUNT}};
}
export function normalizeEnsemble(row,point,now=Date.now()){
 const a=axis(row,point,now),members=Object.fromEntries(ENSEMBLE_FIELDS.map(v=>[v,memberKeys(v).map(k=>field(row,k,SURFACE_FIELDS[v],a.times.length))]));
 const rows=a.times.slice(a.first,a.first+24).map((time,j)=>{
  const i=a.first+j;
  return {time,from:time-HOUR,temperature:summarizeMembers(members.temperature_2m.map(x=>x[i])),rain:summarizeMembers(members.precipitation.map(x=>x[i]),1)};
 });
 // Total over identical complete-hour windows, independently summed per member, never sum hourly quantiles.
 const count=Math.min(24,a.times.length-a.first);
 const totals=members.precipitation.map(series=>{const v=series.slice(a.first,a.first+count);return v.length===count&&v.every(valid)?v.reduce((sum,x)=>sum+x,0):null;});
 return {model:'gfs025',grid:a.grid,runAt:null,queriedAt:now,rows,accumulation:{from:a.times[a.first]-HOUR,to:a.times[a.first+count-1],hours:count,summary:summarizeMembers(totals,10)},calibrated:false};
}

export const PROFILE_LEVELS=Object.freeze([1000,925,850,700,500,300,250]);
export const PROFILE_FIELDS=Object.freeze({
 surface_pressure:['hPa',500,1100],cape:['J/kg',0,15000],convective_inhibition:['J/kg',-2000,2000],lifted_index:['',-50,50],
 ...Object.fromEntries(PROFILE_LEVELS.flatMap(p=>[
 ['temperature_'+p+'hPa',['°C',-100,65]],['relative_humidity_'+p+'hPa',['%',0,100]],['wind_speed_'+p+'hPa',['km/h',0,400]],['wind_direction_'+p+'hPa',['°',0,360]],['geopotential_height_'+p+'hPa',['m',-500,22000]]
 ]))
});
export function profileUrl(point){
 const u=new URL(forecastUrl(point,'gfs_seamless'));u.searchParams.set('hourly',Object.keys(PROFILE_FIELDS).join(','));return u.toString();
}
// Wind direction is meteorological (where wind comes from). Components in m/s.
export function windVector(speedKmh,direction){
 if(!valid(speedKmh)||speedKmh<0||speedKmh>400||!valid(direction)||direction<0||direction>360)return null;
 const angle=direction*Math.PI/180,speed=speedKmh/3.6;
 return {u:-speed*Math.sin(angle),v:-speed*Math.cos(angle)};
}
// Approximate dew point from temperature and relative humidity over liquid water.
// Suppress where the approximation is not suitable, notably very cold/ice levels.
export function approximateDewPoint(t,rh){
 if(!valid(t)||t< -40||t>60||!valid(rh)||rh<=0||rh>100)return null;
 const a=17.625,b=243.04,g=Math.log(rh/100)+a*t/(b+t),d=b*g/(a-g);
 return valid(d)&&d<=t+.001&&d>=-100?Math.min(d,t):null;
}
export function pressureLayerShear(lower,upper){
 if(!lower||!upper||lower.pressureHpa<=upper.pressureHpa||!valid(lower.heightM)||!valid(upper.heightM)||upper.heightM<=lower.heightM)return null;
 const a=windVector(lower.windKmh,lower.directionDeg),b=windVector(upper.windKmh,upper.directionDeg);if(!a||!b)return null;
 return {lowerHpa:lower.pressureHpa,upperHpa:upper.pressureHpa,depthM:upper.heightM-lower.heightM,speedMs:Math.hypot(b.u-a.u,b.v-a.v)};
}
export function normalizeProfile(row,point,now=Date.now()){
 const a=axis(row,point,now),fields=Object.fromEntries(Object.entries(PROFILE_FIELDS).map(([k,s])=>[k,field(row,k,s,a.times.length)]));
 const rows=a.times.slice(a.first,a.first+24).map((time,j)=>{
  const i=a.first+j,get=k=>fields[k][i],surfacePressure=get('surface_pressure');
  const levels=[];
  if(valid(surfacePressure))for(const p of PROFILE_LEVELS){
   if(p>surfacePressure)continue;
   const t=get('temperature_'+p+'hPa'),rh=get('relative_humidity_'+p+'hPa'),heightM=get('geopotential_height_'+p+'hPa');
   if(!valid(heightM)||!valid(t))continue;
   if(levels.length&&heightM<=levels.at(-1).heightM)continue;
   levels.push({pressureHpa:p,heightM,temperatureC:t,relativeHumidity:rh,dewPointApproxC:approximateDewPoint(t,rh),windKmh:get('wind_speed_'+p+'hPa'),directionDeg:get('wind_direction_'+p+'hPa')});
  }
  const shear=pressureLayerShear(levels.find(x=>x.pressureHpa===850),levels.find(x=>x.pressureHpa===500));
  return {time,from:time-HOUR,surfacePressure,cape:get('cape'),cin:get('convective_inhibition'),liftedIndex:get('lifted_index'),levels,shear850500:shear};
 });
 return {model:'gfs_seamless',grid:a.grid,queriedAt:now,runAt:null,forecastNotSounding:true,rows};
}
