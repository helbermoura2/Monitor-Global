package top.monitorglobal.tv;
import android.app.*;
import android.content.Intent;
import android.content.Context;
import com.google.firebase.messaging.*;
import top.monitorglobal.mobile.R;
public final class PhoneMessagingService extends FirebaseMessagingService {
 @Override public void onNewToken(String token){if(PhonePush.enabled(this)&&PhonePush.configured())PhonePush.initialize(this);}
 @android.annotation.SuppressLint("MissingPermission")
 @Override public void onMessageReceived(RemoteMessage message){
  if(!PhonePush.enabled(this)||!PhonePush.allowed(this))return;
  String noticeRaw=message.getData().get("notice");if(noticeRaw!=null){PhoneNotice n=PhoneNotice.parse(noticeRaw,System.currentTimeMillis());if(n!=null&&PhonePush.categoryEnabled(this,n.kind))postNotice(this,n);return;}
  String raw=message.getData().get("alert");Alert a=PhonePushPayload.parse(raw,System.currentTimeMillis());if(a==null||!PhonePush.categoryEnabled(this,a.kind))return;
  post(this,a,raw);
 }
 @android.annotation.SuppressLint("MissingPermission")
 static boolean post(Context c,Alert a,String raw){
  if(!PhonePush.allowed(c)||!a.id.equals("local-notification-test")&&!PhonePush.categoryEnabled(c,a.kind))return false;
  String tag=PhonePushPayload.tag(a.id),last=PhonePush.prefs(c).getString(tag,"");if(last.equals(a.version))return true;
  PhonePush.channels(c);String channel=a.quietInformation()?"information":a.kind.equals("tsunami")?"tsunami":"seismic";
  Intent intent=new Intent(c,PhoneActivity.class).putExtra(PhonePush.EXTRA,raw).setAction(tag).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  PendingIntent tap=PendingIntent.getActivity(c,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification notification=new Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_notification).setContentTitle(a.title).setContentText(a.detail).setStyle(new Notification.BigTextStyle().bigText(a.detail)).setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(!a.id.equals("local-notification-test")).setWhen(a.issuedAt).setShowWhen(true).setCategory(Notification.CATEGORY_EVENT).build();
  try{c.getSystemService(NotificationManager.class).notify(tag,0,notification);PhonePush.prefs(c).edit().putString(tag,a.version).apply();pruneHistory(c);MosaicoMobileSinkClient.sendPushAlert(c,a);return true;}catch(SecurityException ignored){return false;}
 }
 @android.annotation.SuppressLint("MissingPermission")
 static boolean postNotice(Context c,PhoneNotice n){if(!PhonePush.enabled(c)||!PhonePush.allowed(c)||!PhonePush.categoryEnabled(c,n.kind))return false;String tag=PhonePushPayload.tag(n.id);if(n.version.equals(PhonePush.prefs(c).getString(tag,"")))return true;PhonePush.channels(c);Intent intent=new Intent(c,PhoneActivity.class).putExtra(PhonePush.ROUTE,n.kind).setAction(tag).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);PendingIntent tap=PendingIntent.getActivity(c,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);Notification notification=new Notification.Builder(c,n.kind).setSmallIcon(R.drawable.ic_notification).setContentTitle(n.title).setContentText(n.body).setStyle(new Notification.BigTextStyle().bigText(n.body)).setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(true).setWhen(n.issuedAt).setTimeoutAfter(Math.max(1,n.expiresAt-System.currentTimeMillis())).setCategory(n.kind.equals("daily")?Notification.CATEGORY_EVENT:Notification.CATEGORY_STATUS).build();try{c.getSystemService(NotificationManager.class).notify(tag,0,notification);PhonePush.prefs(c).edit().putString(tag,n.version).apply();pruneHistory(c);MosaicoMobileSinkClient.sendNotice(c,n);return true;}catch(SecurityException ignored){return false;}}
 private static void pruneHistory(Context c){android.content.SharedPreferences p=PhonePush.prefs(c);java.util.List<String> keys=new java.util.ArrayList<>();for(String k:p.getAll().keySet())if(k.startsWith("push-"))keys.add(k);if(keys.size()>120){android.content.SharedPreferences.Editor e=p.edit();for(int i=0;i<keys.size()-120;i++)e.remove(keys.get(i));e.apply();}}
}

