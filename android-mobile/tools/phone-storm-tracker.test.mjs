import {test} from 'node:test';
import assert from 'node:assert/strict';
import {prepareGrid,track,observedFeatures,experimentalCandidates} from '../app/src/main/assets/phone-storm-tracker.mjs';
import {sanitizeRecord,describe} from '../app/src/main/assets/phone-meteo-history.mjs';

const now=1800000000000;
function frame(time,shift=0,overrides={}){
 const size=20,values=new Int16Array(size*size).fill(-30);
 for(let y=8;y<13;y++)for(let x=8+shift;x<13+shift;x++)values[y*size+x]=55;
 return {
  lon:Array.from({length:size},(_,i)=>-50+i*.05),
  lat:Array.from({length:size},(_,i)=>-19-i*.05),
  values,time,radar:'5/11/18',owner:'RainViewer',product:'rainviewer',altitude:null,
  ...overrides
 };
}

test('prepareGrid validates a regular observed-radar grid without a decoder module',()=>{
 const grid=prepareGrid(frame(now));
 assert.equal(grid.x.size,20);
 assert.equal(grid.y.size,20);
 assert.throws(()=>prepareGrid({lon:[0,1,3],lat:[0,1],values:new Int16Array(6)}),/Nonregular/);
 assert.throws(()=>prepareGrid({lon:[0,1],lat:[0,1],values:new Int16Array(3)}),/dimensions/);
});

test('track links RainViewer cores between two observed frames',()=>{
 const result=track(frame(now-600000),frame(now,1),now);
 assert.equal(result.status,'ok');
 assert.equal(result.tracks.length,1);
 assert.ok(result.tracks[0].speedKmh>0);
 const features=observedFeatures(result);
 assert.equal(features.features.filter(f=>f.geometry.type==='Point').length,1);
});

test('track refuses non-RainViewer or mismatched frames',()=>{
 assert.equal(track(frame(now-600000,0,{product:'other',owner:'Other',altitude:3000}),frame(now,1,{product:'other',owner:'Other',altitude:3000}),now).status,'incompatible');
 assert.equal(track(frame(now-600000,0,{radar:'5/11/19'}),frame(now,1),now).status,'incompatible');
 assert.equal(track(frame(now-3600000),frame(now,1),now).status,'incompatible');
});

test('experimental candidates screen persistent cores against model samples',()=>{
 const result=track(frame(now-600000),frame(now,1),now);
 const catalogue={policy:'national-meteo-v1',forecast:{status:'sampled',at:now,validUntil:now+3600000,environmentValid:1,
  samples:[{lon:result.tracks[0].current[0],lat:result.tracks[0].current[1],
   potential:[{at:now,profiles:[{model:'icon_seamless',cape:1700,shear850500:18}]}]}]}};
 assert.equal(experimentalCandidates(result,catalogue,now).length,1);
 assert.equal(experimentalCandidates(result,{...catalogue,policy:'other'},now),null);
});

test('history keeps RainViewer tracker records and drops legacy radar products',()=>{
 const record=sanitizeRecord({kind:'radar',product:'Storm Tracker',radar:'RainViewer',owner:'RainViewer',
  time:now,previousTime:now-600000,tracks:3},now);
 assert.equal(record.tracks,3);
 assert.match(describe(record).source,/RainViewer/);
 assert.equal(sanitizeRecord({kind:'radar',product:'Radar antigo',radar:'x',owner:'y',altitude:3000,
  time:now,previousTime:now-600000,tracks:3},now),null);
});
