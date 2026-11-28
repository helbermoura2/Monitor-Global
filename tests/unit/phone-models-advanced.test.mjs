import test from 'node:test';import assert from 'node:assert/strict';
import {forecastUrl,normalizeSurface,compareSurface,normalizeEnsemble,memberKeys,quantile,summarizeMembers,HOUR,SURFACE_FIELDS} from '../../android-mobile/app/src/main/assets/phone-models-advanced.mjs';
const point={lat:-23.55,lon:-46.633},now=Date.parse('2026-11-28T18:30:00Z'),start=Date.parse('2026-11-28T00:00:00Z');
function fixture(){return {latitude:point.lat,longitude:point.lon,utc_offset_seconds:0,elevation:760,hourly:{time:Array.from({length:48},(_,i)=>(start+i*HOUR)/1000)},hourly_units:{}};}
function add(r,k,unit,x){r.hourly_units[k]=unit;r.hourly[k]=Array(48).fill(x);}
test('surface units, complete hours and aligned comparisons',()=>{
 const a=fixture(),b=fixture();
 for(const [k,[u]] of Object.entries(SURFACE_FIELDS)){add(a,k,u,k==='surface_pressure'?930:10);add(b,k,u,k==='surface_pressure'?930:15);}
 b.hourly_units.temperature_2m='°F';b.hourly.precipitation[20]=null;
 const g=normalizeSurface(a,point,'gfs_seamless',now),e=normalizeSurface(b,point,'ecmwf_ifs025',now);
 assert.equal(g.rows[0].from,Date.parse('2026-11-28T19:00:00Z'));assert.equal(g.rows[0].time,Date.parse('2026-11-28T20:00:00Z'));assert.equal(g.rows.length,24);assert.equal(g.runAt,null);
 const aligned=compareSurface([g,e]);assert.equal(aligned[0].models.gfs_seamless.values,undefined);assert.equal(aligned[0].models.gfs_seamless.temperature_2m,10);assert.equal(aligned[0].models.ecmwf_ifs025.temperature_2m,null);assert.equal(aligned[0].models.ecmwf_ifs025.precipitation,null);
 assert.throws(()=>normalizeSurface({...a,latitude:0},point,'gfs_seamless',now));assert.throws(()=>normalizeSurface({...a,utc_offset_seconds:-10800},point,'gfs_seamless',now));assert.throws(()=>compareSurface([g,g]));
});
test('31 members, exact quantiles, complete window accumulation',()=>{
 const r=fixture();for(const v of ['temperature_2m','precipitation'])memberKeys(v).forEach((k,i)=>add(r,k,v==='precipitation'?'mm':'°C',v==='precipitation'?i/10:i));
 const g=normalizeEnsemble(r,point,now);assert.equal(g.calibrated,false);assert.equal(g.rows[0].rain.available,31);assert.equal(g.rows[0].rain.p10,.3);assert.equal(g.rows[0].rain.p50,1.5);assert.equal(g.rows[0].rain.p90,2.7);assert.equal(g.rows[0].rain.exceedance.count,21);assert.equal(g.accumulation.hours,24);assert(Math.abs(g.accumulation.summary.p50-36)<1e-9);
 r.hourly.precipitation_member07[20]=null;const partial=normalizeEnsemble(r,point,now);assert.equal(partial.rows[0].rain.available,30);assert.equal(partial.rows[0].rain.p50,null);assert.equal(partial.rows[0].rain.exceedance,null);assert.equal(partial.accumulation.summary.p50,null);
});
test('bounded URL and quantile cases',()=>{
 const u=new URL(forecastUrl(point,'ensemble'));assert.equal(u.host,'ensemble-api.open-meteo.com');assert.equal(u.searchParams.get('models'),'gfs025');assert.equal(u.searchParams.get('forecast_days'),'2');
 assert.throws(()=>forecastUrl({lat:80,lon:50},'ensemble'));assert.throws(()=>forecastUrl(point,'random'));
 assert.equal(quantile([10,0],.25),2.5);assert.equal(quantile([null],.5),null);assert.equal(summarizeMembers(Array(30).fill(0),1).p50,null);
});
