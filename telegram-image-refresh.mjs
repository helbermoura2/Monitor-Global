import {telegramIsBrazil} from './worker/brazil-boundary.mjs';

// v4 (2026-12-18): isolines clipped inside the map rectangle — v3 cards
// regenerate so the circles stop invading the bronze above/below the map.
export const TUAL_CARD_VERSION = 'telegram-imperial-bronze-tual-v4';

export function telegramCardVersion(event) {
 const {mag,lat,lon,initialMag,cardImageVersion} = typeof event === 'object' && event ? event : {mag:event};
 // Regra do Helber (2026-12-18): nasceu M6+ (ou Brasil), fica no layout
 // bronze que fizemos mesmo rebaixado para 5,9 ou abaixo — a identidade
 // não muda no meio da vida do alerta. O canal só recebe Brasil ou M6+
 // na origem, então toda atualização/revisão mantém o bronze.
 return Number(mag) >= 6 || Number(initialMag) >= 6 || String(cardImageVersion || '').startsWith('telegram-imperial-bronze-tual-') || telegramIsBrazil(Number(lat), Number(lon))
  ? TUAL_CARD_VERSION : 'telegram-glass-v19';
}
export function imageRefreshInterval(record,now=Date.now()){const age=now-Date.parse(record.timeIso);return Number(record.currentEvent?.mag??record.mag)>=5.5&&age>=0&&age<3600000?60000:300000;}
export function imageRefreshDue(record,now=Date.now()){
 const age=now-Date.parse(record.timeIso);if(record.aliasOf||record.baseline||record.delivery!=='sent'||record.messageType!=='photo'||!record.messageId||!Number.isFinite(age)||age<0||age>=(['warning','watch','advisory'].includes(record.currentEvent?.imageTsunami?.state)?72*3600000:86400000)||now-(record.imageExposureCheckedAt||0)<30000)return false;
 const pending=record.imageExposureVersion==='pending'||record.currentEvent?.imageExposure?.upstreamStatus==='pending';
 return record.cardImageVersion!==telegramCardVersion({...record.currentEvent??record,initialMag:record.initialMag??record.mag,cardImageVersion:record.cardImageVersion})||now-(record.imageShakingCheckedAt||0)>=imageRefreshInterval(record,now)||pending&&age<1200000;
}
export function selectImageRefreshes(records,now=Date.now()){return records.filter(r=>imageRefreshDue(r,now)).sort((a,b)=>((a.imageShakingCheckedAt||0)+imageRefreshInterval(a,now))-((b.imageShakingCheckedAt||0)+imageRefreshInterval(b,now))).slice(0,3);}

