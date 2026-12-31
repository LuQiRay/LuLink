package dev.luqi.link;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.provider.Settings;
import android.widget.*;
import java.util.*;

final class NoticeSettings {
 final Main a;
 final SharedPreferences p;
 final TextView status;
 final Switch enable,details;
 boolean syncing;
 NoticeSettings(Main activity,LinearLayout root){
  a=activity;p=Notices.settings(a);
  LinearLayout card=a.block(root,a.card);
  a.label(card,"应用通知转发",18,a.ink).setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
  status=a.label(card,"",14,a.muted);
  a.label(card,"独立于投屏服务。系统会授权读取通知，仅将选中应用的新通知发送到已配置的飞书群。默认隐藏标题和正文。",13,a.muted);
  a.button(card,"1   管理通知使用权  ›",a.blue,()->{
   try{a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
   catch(Exception ex){toast("请在系统设置中搜索通知使用权");}
  });
  a.button(card,"2   选择转发应用  ›",a.blue,this::pick);
  details=toggle(card,"包含标题和正文");
  enable=toggle(card,"开启飞书通知转发");
  details.setOnCheckedChangeListener((v,on)->{
   if(syncing)return;
   if(!on){save("body",false);return;}
   refresh();
   new AlertDialog.Builder(a).setTitle("转发通知正文？").setMessage("标题、聊天内容等可能被群成员看到。会过滤常见验证码和部分数字，但无法保证识别全部敏感信息。请只选择可信应用和群组。")
    .setNegativeButton("取消",null).setPositiveButton("转发正文",(d,w)->save("body",true)).show();
  });
  enable.setOnCheckedChangeListener((v,on)->{
   if(syncing)return;
   if(!on){Notices.disable(a);refresh();return;}
   if(!Feishu.prefs(a).contains("data"))toast("请先配置飞书机器人");
   else if(!Notices.access(a))toast("请先授予 LuLink 通知使用权");
   else if(apps().isEmpty())toast("请先选择转发应用");
   else {Notices.last="等待新通知";save("enabled",true);}
   refresh();
  });
  a.button(card,"发送示例通知卡片",a.blue,()->{
   if(!Feishu.prefs(a).contains("data")){a.configureBot();return;}
   String config=Feishu.prefs(a).getString("iv","");
   boolean full=p.getBoolean("body",false);
   new Thread(()->{
    try{Feishu.post(a,Cards.notice("快递提醒",full?"包裹已送达":"",full?"这是一条示例消息，未读取真实通知。":"",android.os.Build.MODEL,System.currentTimeMillis(),true),config);}
    catch(Exception e){Feishu.result="卡片生成失败";}
   }).start();
  });
  refresh();
 }
 Switch toggle(LinearLayout l,String s){
  Switch sw=new Switch(a);sw.setText(s);sw.setTextSize(16);sw.setTextColor(a.ink);l.addView(sw,-1,a.dp(48));return sw;
 }
 void toast(String s){Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
 Set<String> apps(){return new HashSet<>(p.getStringSet("apps",Collections.emptySet()));}
 void save(String field,boolean flag){
  p.edit().putBoolean(field,flag).putString("generation",UUID.randomUUID().toString()).apply();refresh();
 }
 void refresh(){
  syncing=true;
  boolean active=p.getBoolean("enabled",false);
  enable.setChecked(active);
  details.setChecked(p.getBoolean("body",false));
  String label=(Notices.connected?"监听已连接":Notices.access(a)?"等待系统连接":"未授权")+" · 已选 "+apps().size()+" 个应用\n"+Notices.last;
  if(!status.getText().toString().equals(label))status.setText(label);
  syncing=false;
 }
 void pick(){
  Set<String> chosen=apps();
  new Thread(()->{
   PackageManager pm=a.getPackageManager();
   Map<String,String> names=new HashMap<>();
   for(String id:chosen)names.put(id,id);
   for(ResolveInfo r:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
    String id=r.activityInfo.packageName;
    if(!Rule.blocked(id))names.put(id,r.loadLabel(pm).toString());
   }
   List<String> ids=new ArrayList<>(names.keySet());
   ids.sort(Comparator.comparing((String id)->!chosen.contains(id)).thenComparing(id->names.get(id)));
   a.runOnUiThread(()->{
    if(a.isFinishing()||a.isDestroyed())return;
    String[] items=new String[ids.size()];boolean[] checks=new boolean[ids.size()];
    for(int i=0;i<items.length;i++){items[i]=names.get(ids.get(i))+"\n"+ids.get(i);checks[i]=chosen.contains(ids.get(i));}
    new AlertDialog.Builder(a).setTitle("仅转发勾选的应用").setMultiChoiceItems(items,checks,(d,i,on)->{
      if(on)chosen.add(ids.get(i));else chosen.remove(ids.get(i));
    }).setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
      p.edit().putStringSet("apps",chosen).putString("generation",UUID.randomUUID().toString()).apply();
      if(chosen.isEmpty())Notices.disable(a);
      refresh();
    }).show();
   });
  }).start();
 }
}
