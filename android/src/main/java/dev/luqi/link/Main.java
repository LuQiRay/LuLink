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
  label(box,"局域网控制   /   安卓端  0.1.3",14,muted).setPadding(0,0,0,dp(24));
  LinearLayout top=block(box,soft);
  state=label(top,"",23,blue);state.setTypeface(Typeface.DEFAULT_BOLD);
  hint=label(top,"",14,muted);hint.setPadding(0,dp(2),0,dp(18));
  main=button(top,"开启控制",Color.WHITE,()->{if(Host.running)stopLink();else startLink();});
  LinearLayout nearby=block(box,card);
  label(nearby,"连接 iPhone",19,ink).setTypeface(Typeface.DEFAULT_BOLD);
  network=label(nearby,"",14,muted);
  pair=button(nearby,"显示配对码",blue,()->{show=!show;render();});
  round(pair,soft);
  qr=new ImageView(this);qr.setAdjustViewBounds(true);qr.setMaxHeight(dp(300));nearby.addView(qr,-1,-2);
  label(nearby,"仅向自己的 iPhone 展示配对码。扫码后请留意本机的 Root 授权提示。",13,muted);
  LinearLayout settings=block(box,card);
  label(settings,"连接诊断",18,ink).setTypeface(Typeface.DEFAULT_BOLD);
  diag=label(settings,"",14,muted);diag.setTextIsSelectable(true);
  button(settings,"复制诊断信息",blue,()->{
   getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("LuLink","LuLink 0.1.3 · "+Build.MODEL+" · Android "+Build.VERSION.RELEASE+"\n"+diag.getText()));
   Toast.makeText(this,"已复制，不含配对码",Toast.LENGTH_SHORT).show();
  });
  button(settings,"应用信息与权限  ›",ink,()->startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))));
  button(settings,"撤销全部配对",red,()->new AlertDialog.Builder(this).setTitle("撤销全部配对？").setMessage("将停止控制，所有设备都需要重新扫码。").setNegativeButton("取消",null).setPositiveButton("撤销",(d,w)->{
   stopLink();getSharedPreferences("auth",0).edit().clear().commit();
  }).show());
 }
 public void onResume(){super.onResume();previous="";refresh();}
 public void onPause(){h.removeCallbacksAndMessages(null);show=false;qr.setImageDrawable(null);last="";getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);super.onPause();}
 void refresh(){render();h.postDelayed(this::refresh,400);}
 void render(){
  String s=Host.status,e=Host.error;
  boolean on=Host.running,ready=on&&!Host.code.isEmpty(),busy=s.startsWith("已认证")||s.startsWith("正在控制");
  if(!ready||busy)show=false;
  String key=s+e+on+ready+show+Host.address+Host.lastIssue;
  if(key.equals(previous))return;
  previous=key;
  state.setText(ready&&!busy&&!s.startsWith("等待重连")?"等待连接":s);
  state.setTextColor(e.isEmpty()?blue:red);
  hint.setText(!e.isEmpty()?e:busy?s:ready?"在 iPhone 中打开 LuLink 扫码连接":"两台手机请连接同一个可信 Wi-Fi");
  main.setText(on?"停止控制":e.isEmpty()?"开启控制":"重新尝试");
  round(main,on?0xff475a77:0xff006aff);
  network.setText(ready?"Wi-Fi   ·   "+Host.address+" : 48217":"开启控制后可查看配对码");
  pair.setEnabled(ready&&!busy);pair.setAlpha(pair.isEnabled()?1f:0.45f);
  pair.setText(show?"隐藏配对码":"显示配对码");
  diag.setText(e.isEmpty()?s+"\n"+(ready?"本机 TLS 自检通过，端口已监听":"尚未开始监听"):e);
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
