import test from 'node:test';import assert from 'node:assert/strict';
import {normalizeProfile,profileUrl,approximateDewPoint,windVector,pressureLayerShear,PROFILE_FIELDS,PROFILE_LEVELS,HOUR} from '../../android-mobile/app/src/main/assets/phone-models-advanced.mjs';
const point={lat:-23.55,lon:-46.633},now=Date.parse('2026-11-28T18:30:00Z'),start=Date.parse('2026-11-28T00:00:00Z');
function fixture(){
 const h={time:Array.from({length:48},(_,i)=>(start+i*HOUR)/1000)},u={};
 for(const [k,[unit]] of Object.entries(PROFILE_FIELDS)){u[k]=unit;h[k]=Array(48).fill(0);}
 h.surface_pressure.fill(930);h.cape.fill(500);h.convective_inhibition.fill(25);h.lifted_index.fill(-2);
 PROFILE_LEVELS.forEach((p,i)=>{h['temperature_'+p+'hPa'].fill(25-i*8);h['relative_humidity_'+p+'hPa'].fill(70);h['geopotential_height_'+p+'hPa'].fill(100+i*1500);h['wind_speed_'+p+'hPa'].fill(36);h['wind_direction_'+p+'hPa'].fill(p===500?270:90);});
 return {latitude:point.lat,longitude:point.lon,utc_offset_seconds:0,hourly:h,hourly_units:u};
}
test('profile excludes levels below surface, labels derived values and exact pressure layer',()=>{
 const p=normalizeProfile(fixture(),point,now),r=p.rows[0];
 assert.equal(p.forecastNotSounding,true);assert.equal(p.runAt,null);assert.equal(r.cape,500);assert.equal(r.cin,25);assert.equal(r.liftedIndex,-2);
 assert.deepEqual(r.levels.map(x=>x.pressureHpa),[925,850,700,500,300,250]);
 assert.equal(r.shear850500.lowerHpa,850);assert.equal(r.shear850500.upperHpa,500);assert(Math.abs(r.shear850500.speedMs-20)<1e-9);
 const u=new URL(profileUrl(point));assert.equal(u.searchParams.get('models'),'gfs_seamless');assert(u.searchParams.get('hourly').includes('temperature_250hPa'));
});
test('missing surface or invalid units suppress affected quantities',()=>{
 const r=fixture();r.hourly_units.surface_pressure='Pa';assert.equal(normalizeProfile(r,point,now).rows[0].levels.length,0);
 r.hourly_units.surface_pressure='hPa';r.hourly_units.wind_speed_500hPa='m/s';assert.equal(normalizeProfile(r,point,now).rows[0].shear850500,null);
 r.hourly_units.wind_speed_500hPa='km/h';r.hourly.geopotential_height_500hPa.fill(1);assert.equal(normalizeProfile(r,point,now).rows[0].shear850500,null);
});
test('dew point approximation and vector convention',()=>{
 assert.equal(approximateDewPoint(20,100),20);assert(Math.abs(approximateDewPoint(20,50)-9.26)<.1);
 assert.equal(approximateDewPoint(-45,70),null);assert.equal(approximateDewPoint(20,0),null);
 const v=windVector(36,90);assert(Math.abs(v.u+10)<1e-9);assert(Math.abs(v.v)<1e-9);
 assert.equal(pressureLayerShear(null,null),null);
});
