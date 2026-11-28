import test from 'node:test';import assert from 'node:assert/strict';
import {explainForecast} from '../../android-mobile/app/src/main/assets/phone-meteo-explain.mjs';
const now=Date.parse('2026-11-28T19:00:00Z'),time=now+3600000;
const build=(kind,row)=>({kind,queriedAt:now,rows:[{time,from:now,...row}]});
test('comparison reports actual spread and missing models without false risk',()=>{
 const d=build('comparison',{models:{gfs_seamless:{precipitation:0},ecmwf_ifs025:{precipitation:4.2},icon_global:{precipitation:null}}});
 const r=explainForecast(d,time,'precipitation',now);
 assert.equal(r.mode,'rules-local');assert.equal(r.officialAlert,false);assert.equal(r.calibrated,false);assert(r.lines.some(x=>x.includes('4,2 mm')));assert(r.lines.some(x=>x.includes('1/2 modelos')));assert(r.notes.some(x=>x.includes('incompleta')));
 const single=build('comparison',{models:{gfs_seamless:{precipitation:0}}});assert.match(explainForecast(single,time,'precipitation',now).lines[0],/apenas GFS/);
});
test('ensemble does not invent statistics for incomplete members',()=>{
 const d=build('ensemble',{rain:{available:30,expected:31,p10:0,p50:1,p90:3,exceedance:{count:20,threshold:1}}});
 const r=explainForecast(d,time,'precipitation',now);assert.match(r.lines[0],/30\/31/);assert(!r.lines.some(x=>x.includes('20/31')));
 d.rows[0].rain.available=31;const full=explainForecast(d,time,'precipitation',now);assert(full.lines.some(x=>x.includes('20/31')));assert(full.lines.some(x=>x.includes('não probabilidade calibrada')));
});
test('profile and expiration',()=>{
 const d=build('profile',{cape:0,cin:null,liftedIndex:-2,shear850500:{lowerHpa:850,upperHpa:500,speedMs:8,depthM:4400}});
 const r=explainForecast(d,time,'cape',now);assert(r.lines.some(x=>x.includes('CAPE 0')));assert(r.lines.some(x=>x.includes('CIN indisponível')));assert(r.lines.some(x=>x.includes('8 m/s')));assert(r.notes.some(x=>x.includes('não determinam')));
 assert.equal(explainForecast(d,time,'cape',now+1),null);assert.equal(explainForecast({...d,queriedAt:now-600000},time,'cape',now),null);assert.equal(explainForecast(d,time+3600000,'cape',now),null);
});
