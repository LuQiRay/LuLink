package dev.luqi.link;
import android.app.*;
import android.os.*;
import android.content.*;
import android.widget.*;
import android.graphics.*;
import android.view.*;
import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;
public class Main extends Activity {
 final Handler h=new Handler(Looper.getMainLooper());
 ImageView qr;
 TextView state;
 String last="";
 boolean show;
 void button(LinearLayout box,String label,Runnable r){
  Button b=new Button(this);b.setText(label);b.setOnClickListener(v->r.run());box.addView(b);
 }
 public void onCreate(Bundle b){
  super.onCreate(b);

  ScrollView scroll=new ScrollView(this);
  LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(48,110,48,90);
  scroll.addView(box);setContentView(scroll);
  TextView title=new TextView(this);title.setText("LuLink   /   安卓端");title.setTextSize(29);box.addView(title);
  state=new TextView(this);state.setPadding(0,40,0,40);state.setTextSize(17);box.addView(state);
  button(box,"开启局域网控制",()->{
   if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0){
    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},1);return;
   }
   startForegroundService(new Intent(this,Host.class));
  });
  button(box,"显示或隐藏配对码",()->show=!show);
  qr=new ImageView(this);box.addView(qr);
  TextView hint=new TextView(this);hint.setText("请仅在可信 Wi-Fi 下使用。扫码者可控制本机，请勿分享二维码。扫码后配对码会自动隐藏。首次连接请在本机确认 Root 授权。");box.addView(hint);
  button(box,"停止控制",()->stopService(new Intent(this,Host.class)));
  button(box,"撤销全部配对并停止",()->{
   stopService(new Intent(this,Host.class));getSharedPreferences("auth",0).edit().clear().commit();show=false;
  });
 }
 public void onResume(){super.onResume();refresh();}
 public void onPause(){h.removeCallbacksAndMessages(null);show=false;qr.setImageDrawable(null);last="";getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);super.onPause();}
 void refresh(){
  state.setText(Host.status);
  if(Host.status.startsWith("已认证")||Host.status.startsWith("正在控制"))show=false;
  String data=show?Host.code:"";
  if(!data.equals(last))try{
   if(data.isEmpty())getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
   else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
   last=data;qr.setImageDrawable(null);
   if(!data.isEmpty()){
    var m=new QRCodeWriter().encode(data,BarcodeFormat.QR_CODE,720,720);
    var img=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888);
    for(int y=0;y<720;y++)for(int x=0;x<720;x++)img.setPixel(x,y,m.get(x,y)?Color.BLACK:Color.WHITE);
    qr.setImageBitmap(img);
   }
  }catch(Exception e){state.setText("二维码生成失败");}
  h.postDelayed(this::refresh,500);
 }
}
