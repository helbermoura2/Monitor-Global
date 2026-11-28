// Explicit model forecast codes only. CAPPI reflectivity is not hail confirmation.
export function hailForecastUrl(point){
 if(!point||!Number.isFinite(point.lat)||!Number.isFinite(point.lon)||point.lat< -35||point.lat>6||point.lon< -75||point.lon> -28)throw Error('Ponto fora da área brasileira');
 return 'https://api.open-meteo.com/v1/forecast?'+new URLSearchParams({latitude:point.lat.toFixed(3),longitude:point.lon.toFixed(3),models:'icon_seamless',hourly:'weather_code',timezone:'GMT',timeformat:'unixtime',forecast_days:'2'});
}
export function normalizeHail(data,point,now=Date.now()){
 if(!data||!point||!Number.isFinite(now)||!Number.isFinite(data.latitude)||!Number.isFinite(data.longitude)||Math.abs(data.latitude-point.lat)>.75||Math.abs(data.longitude-point.lon)>.75||data.utc_offset_seconds!==0||data.hourly_units?.weather_code!=='wmo code')return null;
 const times=data.hourly?.time,codes=data.hourly?.weather_code,allowed=new Set([0,1,2,3,45,48,51,53,55,56,57,61,63,65,66,67,71,73,75,77,80,81,82,85,86,95,96,99]);
 if(!Array.isArray(times)||!Array.isArray(codes)||times.length!==codes.length||times.length<12||times.length>72||times.some((t,i)=>!Number.isSafeInteger(t)||t%3600||i>0&&t-times[i-1]!==3600))return null;
 const rows=times.map((t,i)=>({time:t*1000,code:allowed.has(codes[i])?codes[i]:null})).filter(r=>r.time>=now&&r.time<now+24*3600000);
 if(rows.length!==24)return null;
 return {rows,available:rows.filter(r=>r.code!==null).length,signals:rows.filter(r=>r.code===96||r.code===99)};
}
