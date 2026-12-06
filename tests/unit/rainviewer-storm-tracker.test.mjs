import test from 'node:test';
import assert from 'node:assert/strict';
import {radarGrid,recentPair,tileRegion} from '../../android-mobile/app/src/main/assets/rainviewer-storm-tracker.mjs';
import {track} from '../../android-mobile/app/src/main/assets/phone-storm-tracker.mjs';

const now=1800000000000;
test('selects distinct recent observations and rejects a gap over 20 minutes',()=>{
 const make=(minutes,path)=>({path,time:now/1000-minutes*60});
 const first=make(12,'first'),latest=make(2,'latest');
 assert.deepEqual(recentPair([first,latest],now),[first,latest]);
 assert.equal(recentPair([make(25,'old'),latest],now),null);
 assert.equal(recentPair([make(12,'latest'),latest],now),null);
});
test('national footprint includes northern and southern Brazil',()=>{
 const {coordinates:c}=tileRegion(null);
 assert.ok(c[0][0]<=-74&&c[1][0]>=-34&&c[0][1]>=6&&c[3][1]<=-34);
 const north=tileRegion({lon:-60.02,lat:-3.12}),south=tileRegion({lon:-51.23,lat:-30.03});
 assert.notEqual(north.top,south.top);
});
test('tracks a moving radar echo and refuses to infer it outside the coverage mask',()=>{
 const {left,top,n}=tileRegion({lon:-46.63,lat:-23.55});
 const mask=new Uint8ClampedArray(256*256*4);
 const frame=(time,shift)=>{
  const pixels=new Uint8ClampedArray(mask.length);
  for(let y=125;y<133;y++)for(let x=125+shift;x<133+shift;x++)pixels[(y*256+x)*4+3]=255;
  return {...radarGrid(pixels,mask,left,top,n,()=>48),time,radar:'7/47/72',owner:'RainViewer',product:'rainviewer',altitude:null};
 };
 const past=now-12*60000,latest=now-2*60000;
 const result=track(frame(past,0),frame(latest,4),now);
 assert.equal(result.status,'ok');
 assert.equal(result.tracks.length,1);
 assert.ok(result.tracks[0].current[0]>result.tracks[0].previous[0]);
 mask.fill(255);
 assert.equal(track(frame(past,0),frame(latest,4),now).tracks.length,0);
});
