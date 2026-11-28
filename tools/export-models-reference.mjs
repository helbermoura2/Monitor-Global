import {readFile,writeFile} from 'node:fs/promises';
import {normalizeSurface,normalizeEnsemble,normalizeProfile,compareSurface} from '../android-mobile/app/src/main/assets/phone-models-advanced.mjs';
const root='/tmp/argos-mobile-models',ids=['gfs_seamless','ecmwf_ifs025','icon_global','profiles','ensemble'];
const raw=Object.fromEntries(await Promise.all(ids.map(async id=>[id,JSON.parse(await readFile(root+'/'+id+'.json','utf8'))])));
const {places,now}=raw.gfs_seamless;
const output=places.map((point,i)=>({region:point.region,surface:compareSurface(ids.slice(0,3).map(id=>normalizeSurface(raw[id].rows[i],point,id,now))),profile:normalizeProfile(raw.profiles.rows[i],point,now),ensemble:normalizeEnsemble(raw.ensemble.rows[i],point,now)}));
await writeFile(root+'/normalized.json',JSON.stringify(output));
