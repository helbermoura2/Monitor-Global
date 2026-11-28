import test from 'node:test';import assert from 'node:assert/strict';
import {normalizeInmetCatalog,normalizeMetar,stationFeatures,METAR_IDS} from '../../android-mobile/app/src/main/assets/phone-stations-model.mjs';
const now=Date.parse('2026-11-28T18:20:00Z');
const catalog={CD_ESTACAO:'A472',DC_NOME:'ACAJUTIBA',SG_ESTADO:'BA',SG_ENTIDADE:'INMET',CD_SITUACAO:'Operante',DT_FIM_OPERACAO:null,TP_ESTACAO:'Automatica',VL_LATITUDE:'-11.65444444',VL_LONGITUDE:'-38.01583333',VL_ALTITUDE:'182'};
const metar={icaoId:'SBAR',obsTime:Math.floor(now/1000)-1200,lat:-10.984,lon:-37.07,temp:30,dewp:22,wdir:120,wspd:11,wgst:20,altim:1012,qcField:0,rawOb:'METAR SBAR 281800Z 12011KT 9999 FEW025 30/22 Q1012',name:'Aracaju',elev:4};
test('catalog is never mistaken for a live observation',()=>{
 const out=normalizeInmetCatalog([catalog,catalog,{...catalog,CD_ESTACAO:'A473',VL_LATITUDE:''},{...catalog,CD_ESTACAO:'A474',CD_SITUACAO:'Inoperante'}],'T');
 assert.equal(out.length,1);assert.equal(out[0].region,'NE');assert.equal(out[0].measurements,null);assert.equal(out[0].observedAt,null);
 assert.equal(stationFeatures(out,[-45,-15,-35,-8]).features[0].properties.hasObservation,false);
 assert.equal(normalizeInmetCatalog([{...catalog,CD_ESTACAO:'82353',TP_ESTACAO:'Convencional'}],'M').length,1);
});
test('recent METAR: correct units, actual timestamp, no rain inferred',()=>{
 const [x]=normalizeMetar([metar],now);
 assert.equal(x.observedAt,metar.obsTime*1000);assert.equal(x.measurements.temperatureC,30);assert.equal(x.measurements.pressureSeaLevelHpa,1012);assert(Math.abs(x.measurements.windKmh-20.372)<1e-8);assert.equal(x.measurements.precipitationMm,null);
 assert.equal(x.region,'NE');assert.equal(stationFeatures([x],[-45,-15,-35,-8]).features[0].properties.hasObservation,true);
 assert.equal(stationFeatures([x],[-50,-25,-40,-20]).features.length,0);
});
test('invalid, stale, future, unrelated and duplicate reports',()=>{
 assert.equal(normalizeMetar([{...metar,obsTime:metar.obsTime-9000},{...metar,obsTime:Math.floor(now/1000)+120},{...metar,icaoId:'KJFK'},{...metar,rawOb:'METAR SBSP 281800Z'},{...metar,lat:null}],now).length,0);
 const old={...metar,obsTime:metar.obsTime-600,temp:29};
 assert.equal(normalizeMetar([old,metar,old],now)[0].measurements.temperatureC,30);
});
test('unknown and flagged data remains null; calm has no direction',()=>{
 const [a]=normalizeMetar([{...metar,temp:'',dewp:null,wdir:'VRB',wspd:0,wgst:null,altim:-9999}],now);
 assert.equal(a.measurements.temperatureC,null);assert.equal(a.measurements.dewPointC,null);assert.equal(a.measurements.windKmh,0);assert.equal(a.measurements.windDirectionDeg,null);assert.equal(a.measurements.pressureSeaLevelHpa,null);
 const [b]=normalizeMetar([{...metar,qcField:4}],now);assert.equal(b.measurements.temperatureC,null);assert.equal(b.quality,'unknown_or_flagged');
 assert.equal(METAR_IDS.length,30);
});
