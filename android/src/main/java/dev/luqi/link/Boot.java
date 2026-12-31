package dev.luqi.link;
import android.content.*;
public final class Boot extends BroadcastReceiver {
 public void onReceive(Context context,Intent intent){
  if(!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))return;
  SharedPreferences prefs=context.getSharedPreferences("settings",0);
  if(!prefs.getBoolean("boot",false))return;
  if(android.os.Build.VERSION.SDK_INT>=33&&context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)return;
  try{context.startForegroundService(new Intent(context,Host.class));}
  catch(RuntimeException e){prefs.edit().putString("bootError",Host.detail(e)).apply();}
 }
}
