package dev.luqi.link;

import android.app.*;
import android.os.*;
import android.content.*;
import android.widget.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;

public class Main extends Activity {
 final Handler h=new Handler(Looper.getMainLooper());
 ImageView qr;
 TextView watch;
 NoticeSettings notices;
 TextView state,hint,main,pair,diag,network;
 String last="",previous="";
 boolean show;
 int ink,muted,card,bg,blue,soft,red;
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 LinearLayout block(LinearLayout root,int color){
  LinearLayout l=new LinearLayout(this);l.setOrientation(1);
  l.setPadding(dp(18),dp(13),dp(18),dp(13));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(14);
  root.addView(l,p);round(l,color);return l;
 }
 void round(View v,int color){
  GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(23));v.setBackground(d);
 }
 TextView label(LinearLayout l,String s,int size,int c){
  TextView t=new TextView(this);t.setText(s);t.setTextColor(c);t.setTextSize(size);
  t.setPadding(0,dp(6),0,dp(6));t.setLineSpacing(dp(2),1);l.addView(t,-1,-2);return t;
 }
 TextView button(LinearLayout l,String s,int c,Runnable fn){
  TextView t=label(l,s,16,c);t.setMinHeight(dp(52));t.setGravity(Gravity.CENTER);
  t.setTypeface(Typeface.DEFAULT_BOLD);t.setOnClickListener(v->fn.run());t.setFocusable(true);
  return t;
 }
 void startLink(){
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0){
   requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},1);return;
  }
  try{startForegroundService(new Intent(this,Host.class));}
  catch(Exception e){Host.status="启动失败";Host.error="请求前台服务 · "+Host.detail(e);}
 }
 public void onRequestPermissionsResult(int n,String[] p,int[] r){
  super.onRequestPermissionsResult(n,p,r);
  if(n==2&&r.length>0&&r[0]==0)return;
  if(n==1&&r.length>0&&r[0]==0)startLink();
  else {Host.status="通知权限未开启";Host.error="请在应用信息中允许通知，以便随时停止远程控制。";}
 }
 void stopLink(){show=false;stopService(new Intent(this,Host.class));}
 public void onCreate(Bundle b){
  super.onCreate(b);
  boolean dark=(getResources().getConfiguration().uiMode&48)==32;
  bg=dark?0xff09090b:0xfff5f5f7;card=dark?0xff1d1d20:Color.WHITE;
  ink=dark?0xfff6f6fa:0xff17171b;muted=dark?0xffb2b2ba:0xff64646e;
  soft=dark?0xff172844:0xffeaf2ff;blue=dark?0xff83b7ff:0xff0969e2;red=dark?0xffff8888:0xffc52b38;
  ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(bg);
  LinearLayout box=new LinearLayout(this);box.setOrientation(1);
  scroll.addView(box);setContentView(scroll);
  getWindow().getInsetsController().setSystemBarsAppearance(dark?0:24,24);
  scroll.setOnApplyWindowInsetsListener((v,w)->{
   Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
   box.setPadding(i.left+dp(20),i.top+dp(26),i.right+dp(20),i.bottom+dp(26));return w;
  });
  label(box,"LuLink",35,ink).setTypeface(Typeface.DEFAULT_BOLD);
  label(box,"局域网控制   /   安卓端  0.3.3",14,muted).setPadding(0,0,0,dp(24));
  LinearLayout top=block(box,soft);
  state=label(top,"",23,blue);state.setTypeface(Typeface.DEFAULT_BOLD);
  hint=label(top,"",14,muted);hint.setPadding(0,dp(2),0,dp(18));
  main=button(top,"开启控制",Color.WHITE,()->{if(Host.running)stopLink();else startLink();});
  LinearLayout ap=block(box,card);
  SharedPreferences apPrefs=getSharedPreferences("settings",0);
  String current=apPrefs.getString("hotspot","");
  label(ap,"连接网络",18,ink).setTypeface(Typeface.DEFAULT_BOLD);
  label(ap,current.isEmpty()?"自动选择 Wi-Fi":"热点直连 · "+current,15,blue);
  label(ap,"安卓开热点后，让 iPhone 加入。选择与 iPhone 的 Wi-Fi 详情里「路由器」相同的地址。切换前先停止服务。",13,muted);
  button(ap,"选择热点直连或 Wi-Fi  ›",blue,this::chooseNetwork);
  LinearLayout bot=block(box,card);
  label(bot,"无线 ADB · 飞书通知",18,ink).setTypeface(Typeface.DEFAULT_BOLD);
  watch=label(bot,"",14,muted);
  SharedPreferences cfg=getSharedPreferences("settings",0);
  Switch only=new Switch(this);only.setText("仅监测网络和端口");only.setTextColor(ink);
  only.setChecked(cfg.getBoolean("monitorOnly",false));bot.addView(only,-1,dp(48));
  only.setOnCheckedChangeListener((v,b1)->{
   cfg.edit().putBoolean("monitorOnly",b1).apply();
   Toast.makeText(this,"下次启动服务时生效",Toast.LENGTH_SHORT).show();
  });
  label(bot,"iPhone 无线 ADB 模式不需要电脑。仅监测模式不会打开 48217。保存后开启服务，网络或端口变化时推送局域网地址、端口、电量和锁屏状态。",13,muted);
  button(bot,"配置飞书机器人",blue,()->configureBot());
  button(bot,"发送网络测试卡片",blue,()->{
   if(!Feishu.prefs(this).contains("data")){configureBot();return;}
   org.json.JSONObject msg=NetworkWatch.message(this,NetworkWatch.summary,Host.address.isEmpty()?"未监听":Host.address+":48217","",true);
   Feishu.result="正在发送";
   new Thread(()->Feishu.post(getApplicationContext(),msg)).start();
  });
  notices=new NoticeSettings(this,box);
  LinearLayout nearby=block(box,card);
  label(nearby,"连接 iPhone",19,ink).setTypeface(Typeface.DEFAULT_BOLD);
  network=label(nearby,"",14,muted);
  pair=button(nearby,"显示配对码",blue,()->{show=!show;render();});
  round(pair,soft);
  qr=new ImageView(this);qr.setAdjustViewBounds(true);qr.setMaxHeight(dp(300));nearby.addView(qr,-1,-2);
  label(nearby,"仅向自己的 iPhone 展示配对码。扫码后请留意本机的 Root 授权提示。",13,muted);
  LinearLayout touch=block(box,card);
  label(touch,"触控兼容模式",18,ink).setTypeface(Typeface.DEFAULT_BOLD);
  label(touch,"若只能看画面，请在无障碍设置中开启「LuLink 触控」。ADB 兼容触控需关闭「仅监测网络和端口」，重启服务后在 iPhone 扫描本机 LuLink 配对码。无需读取窗口内容。滑动在抬手后执行。",14,muted);
  button(touch,"打开无障碍设置  ›",blue,()->startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  LinearLayout auto=block(box,card);
  SharedPreferences prefs=getSharedPreferences("settings",0);
  Switch boot=new Switch(this);boot.setText("开机自动开启控制");boot.setTextSize(16);boot.setTextColor(ink);
  boot.setChecked(prefs.getBoolean("boot",false));auto.addView(boot,-1,dp(52));
  boot.setOnCheckedChangeListener((v,checked)->{
   prefs.edit().putBoolean("boot",checked).remove("bootError").apply();
   if(checked&&Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)
    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},2);
  });
  label(auto,"首次解锁后等待 Wi-Fi。系统无线调试需单独开启。请在澎湃 OS 中允许自启动和通知。",14,muted);
  if(prefs.contains("bootError"))label(auto,prefs.getString("bootError",""),13,red);
  Switch adb=new Switch(this);adb.setText("旧版电脑 ADB 辅助启动");adb.setTextSize(16);adb.setTextColor(ink);
  adb.setChecked(prefs.getBoolean("adb",false));auto.addView(adb,-1,dp(52));
  adb.setOnCheckedChangeListener((v,checked)->prefs.edit().putBoolean("adb",checked).apply());
  label(auto,"关闭时通过 Root 直连。开启后，下次连接前须在已配对的电脑运行 LuLink-ADB.py。",14,muted);
  button(auto,"开发者选项与无线调试  ›",blue,()->{
   try{startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));}
   catch(Exception err){Toast.makeText(this,"请先开启开发者选项",Toast.LENGTH_SHORT).show();}
  });
  LinearLayout settings=block(box,card);
  label(settings,"连接诊断",18,ink).setTypeface(Typeface.DEFAULT_BOLD);
  diag=label(settings,"",14,muted);diag.setTextIsSelectable(true);
  button(settings,"复制诊断信息",blue,()->{
   getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("LuLink","LuLink 0.3.3 · "+Build.MODEL+" · Android "+Build.VERSION.RELEASE+"\n"+diag.getText()));
   Toast.makeText(this,"已复制，不含配对码",Toast.LENGTH_SHORT).show();
  });
  label(settings,"如果切到后台后画面暂停，请在澎湃 OS 的应用信息中检查省电策略，允许 LuLink 后台运行。",14,muted);
  button(settings,"应用信息与权限  ›",ink,()->startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))));
  button(settings,"撤销全部配对",red,()->new AlertDialog.Builder(this).setTitle("撤销全部配对？").setMessage("将停止控制，所有设备都需要重新扫码。").setNegativeButton("取消",null).setPositiveButton("撤销",(d,w)->{
   stopLink();getSharedPreferences("auth",0).edit().clear().commit();
  }).show());
 }
 void selectNetwork(String ip,int bits){
  SharedPreferences.Editor ed=getSharedPreferences("settings",0).edit().putString("hotspot",ip).putInt("apBits",bits);
  if(!ip.isEmpty())ed.putBoolean("monitorOnly",false).putBoolean("adb",false);
  ed.apply();recreate();
 }
 void chooseNetwork(){
  if(Host.running){Toast.makeText(this,"请先停止服务，再切换网络",Toast.LENGTH_SHORT).show();return;}
  java.util.List<String> choices=Hotspot.options();
  choices.add(0,"自动选择 Wi-Fi");choices.add("手动输入热点网关");
  new AlertDialog.Builder(this).setTitle("连接网络").setItems(choices.toArray(new String[0]),(dlg,i)->{
   if(i==0){selectNetwork("",24);return;}
   if(i<choices.size()-1){
    String[] parts=choices.get(i).split("  ")[1].split("/");
    selectNetwork(parts[0],Integer.parseInt(parts[1]));return;
   }
   EditText field=new EditText(this);field.setHint("热点网关 IPv4");field.setSingleLine();
   new AlertDialog.Builder(this).setTitle("热点网关 · /24").setMessage("填 iPhone 当前 Wi-Fi 详情中的路由器地址。仅支持这台安卓手机上的私有地址。").setView(field)
    .setNegativeButton("取消",null).setPositiveButton("保存",(d,k)->{
      String ip=field.getText().toString().trim();
      new Thread(()->{boolean ok=Hotspot.present(ip);runOnUiThread(()->{
       if(ok)selectNetwork(ip,24);else Toast.makeText(this,"该地址未绑定在本机，请检查热点",Toast.LENGTH_LONG).show();
      });}).start();
    }).show();
  }).show();
 }
 void configureBot(){
  LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(20),0,dp(20),0);
  EditText hook=new EditText(this),secret=new EditText(this);
  hook.setHint("飞书自定义机器人 Webhook");secret.setHint("签名密钥（选填）");
  for(EditText field:new EditText[]{hook,secret}){
   field.setSingleLine();field.setInputType(129);field.setSaveEnabled(false);field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);l.addView(field);
  }
  AlertDialog d=new AlertDialog.Builder(this).setTitle("飞书通知").setMessage("只填写自己信任的群机器人，保存将替换原配置。不会发送配对码或密钥。").setView(l)
   .setNegativeButton("取消",null).setNeutralButton("清除配置",(x,y)->{Notices.disable(this);Feishu.prefs(this).edit().clear().apply();Feishu.result="";})
   .setPositiveButton("保存",null).create();
  d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  d.show();
  d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   try{Feishu.save(this,hook.getText().toString().trim(),secret.getText().toString().trim());Feishu.result="已保存";d.dismiss();}
   catch(IllegalArgumentException ex){hook.setError("请检查 open.feishu.cn 机器人地址");}
   catch(Exception ex){hook.setError("系统密钥存储不可用");}
  });
 }
 public void onResume(){super.onResume();previous="";refresh();}
 public void onPause(){h.removeCallbacksAndMessages(null);show=false;qr.setImageDrawable(null);last="";getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);super.onPause();}
 void refresh(){notices.refresh();render();h.postDelayed(this::refresh,400);}
 void render(){
  String s=Host.status,e=Host.error;
  boolean on=Host.running,ready=on&&!Host.code.isEmpty(),busy=s.startsWith("已认证")||s.startsWith("正在控制");
  if(!ready||busy)show=false;
  String report=NetworkWatch.summary+"\n飞书 · "+(Feishu.prefs(this).contains("data")?"已配置 "+Feishu.result:"未配置");
  String key=report+s+e+on+ready+show+Host.address+Host.lastIssue+(TouchService.active!=null);
  if(key.equals(previous))return;
  previous=key;watch.setText(report);
  state.setText(ready&&!busy&&!s.startsWith("等待重连")?"等待连接":s);
  state.setTextColor(e.isEmpty()?blue:red);
  hint.setText(!e.isEmpty()?e:busy?s:ready?"在 iPhone 中打开 LuLink 扫码连接":"两台手机请连接同一个可信 Wi-Fi");
  main.setText(on?"停止服务":e.isEmpty()?"开启服务":"重新尝试");
  round(main,on?0xff475a77:0xff006aff);
  network.setText(ready?"Wi-Fi   ·   "+Host.address+" : 48217":"开启控制后可查看配对码");
  pair.setEnabled(ready&&!busy);pair.setAlpha(pair.isEnabled()?1f:0.45f);
  pair.setText(show?"隐藏配对码":"显示配对码");
  diag.setText(e.isEmpty()?s+"\n"+(ready?"本机 TLS 自检通过，端口已监听":"尚未开始监听"):e);
  diag.append(TouchService.active==null?"\n输入 · scrcpy":"\n输入 · 无障碍触控已连接");
  if(!Host.lastIssue.isEmpty())diag.append("\n上次断开 · "+Host.lastIssue);
  String data=show?Host.code:"";
  if(!data.equals(last))try{
   if(data.isEmpty())getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
   else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
   last=data;qr.setImageDrawable(null);
   if(!data.isEmpty()){
    var m=new QRCodeWriter().encode(data,BarcodeFormat.QR_CODE,600,600);
    int[] pixels=new int[360000];
    for(int y=0;y<600;y++)for(int x=0;x<600;x++)pixels[600*y+x]=m.get(x,y)?Color.BLACK:Color.WHITE;
    qr.setImageBitmap(Bitmap.createBitmap(pixels,600,600,Bitmap.Config.ARGB_8888));
   }
  }catch(Exception ex){diag.setText("生成配对码 · "+Host.detail(ex));}
 }
}
