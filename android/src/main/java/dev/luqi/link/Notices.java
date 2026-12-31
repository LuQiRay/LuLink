package dev.luqi.link;
import android.app.*;
import android.content.*;
import android.os.*;
import android.service.notification.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

public final class Notices extends NotificationListenerService {
 static volatile boolean connected;
 static volatile String last="暂无转发记录";
 private final Rule rule=new Rule();
 private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,
  new ArrayBlockingQueue<>(12),(r,p)->last="通知过多，已跳过");
 private long next;
 static SharedPreferences settings(Context c){return c.getSharedPreferences("notices",0);}
 static void disable(Context c){
  settings(c).edit().putBoolean("enabled",false).putString("generation",UUID.randomUUID().toString()).apply();
  last="转发已关闭";
 }
 static boolean access(Context c){
  return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(c,Notices.class));
 }
 static boolean allowed(SharedPreferences p,String pkg){
  return !Rule.blocked(pkg)&&p.getBoolean("enabled",false)&&p.getStringSet("apps",Collections.emptySet()).contains(pkg);
 }
 public void onListenerConnected(){connected=true;}
 public void onListenerDisconnected(){connected=false;worker.getQueue().clear();}
 public void onDestroy(){connected=false;worker.shutdownNow();super.onDestroy();}
 private static String text(Bundle e,String field){
  CharSequence s=e.getCharSequence(field);
  return s==null?"":Rule.limit(s.toString().trim(),4096);
 }
 public void onNotificationPosted(StatusBarNotification item){
  if(!connected||item==null||!android.os.Process.myUserHandle().equals(item.getUser()))return;
  String pkg=item.getPackageName();
  SharedPreferences p=settings(this);
  if(!allowed(p,pkg))return;
  Notification n=item.getNotification();
  if(n==null||n.visibility==Notification.VISIBILITY_SECRET||
    (n.flags&(Notification.FLAG_ONGOING_EVENT|Notification.FLAG_FOREGROUND_SERVICE|Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_LOCAL_ONLY))!=0||
    Notification.CATEGORY_SERVICE.equals(n.category)||Notification.CATEGORY_PROGRESS.equals(n.category))return;
  try{
   String config=Feishu.prefs(this).getString("iv","");
   if(config.isEmpty())return;
   String generation=p.getString("generation","");
   boolean detail=p.getBoolean("body",false);
   String title="",body="";
   if(detail){
    title=text(n.extras,Notification.EXTRA_TITLE);
    body=text(n.extras,Notification.EXTRA_BIG_TEXT);
    if(body.isEmpty())body=text(n.extras,Notification.EXTRA_TEXT);
    if(Rule.sensitive(title+" "+body)){last="已跳过疑似验证码或敏感数字";return;}
   }
   String token=item.getKey()+"|"+title+"|"+body;
   String digest=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
   if(!rule.accept(digest,SystemClock.elapsedRealtime()))return;
   final String heading=Rule.limit(title,100),content=Rule.limit(body,480);
   final long when=item.getPostTime();
   worker.execute(()->{
    try{
     long now=SystemClock.elapsedRealtime();
     if(next>now)Thread.sleep(next-now);
     if(!Rule.current(connected&&access(this)&&allowed(p,pkg),generation,p.getString("generation",""),
        config,Feishu.prefs(this).getString("iv",""),System.currentTimeMillis()-when))return;
     String app=pkg;
     try{app=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}
     boolean ok=Feishu.post(this,Cards.notice(Rule.limit(app,42),heading,content,Build.MODEL,when,false),config);
     last=Cards.date(System.currentTimeMillis())+" · "+(ok?"已发送":Feishu.result);
     next=SystemClock.elapsedRealtime()+900;
    }catch(Exception e){last="转发未完成";}
   });
  }catch(Exception e){last="通知格式不支持";}
 }
}
