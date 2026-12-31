package dev.luqi.link;
import android.app.*;
import android.content.*;
import android.net.*;
import android.os.IBinder;
import android.security.keystore.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import javax.net.ssl.*;
import java.nio.file.Files;
import java.util.concurrent.*;

public class Host extends Service {
 static volatile String status="尚未开启",code="";
 volatile boolean live=true;
 volatile ServerSocket listener;
 volatile Socket client;
 volatile LocalServerSocket local;
 final SecureRandom rng=new SecureRandom();
 final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
 public IBinder onBind(Intent i){return null;}
 public int onStartCommand(Intent i,int f,int id){if(i!=null&&"STOP".equals(i.getAction()))stopSelf();return START_NOT_STICKY;}
 void update(String s){
  if(!live)return;
  status=s;
  PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,Host.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE);
  startForeground(7,new Notification.Builder(this,"link").setSmallIcon(android.R.drawable.stat_sys_upload)
    .setContentTitle("LuLink · 局域网控制").setContentText(s).setOngoing(true)
    .addAction(new Notification.Action.Builder(null,"停止",stop).build()).build());
 }
 public void onCreate(){
  super.onCreate();
  getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("link","控制状态",2));
  update("准备连接…");new Thread(this::serve).start();
 }
 static void close(Closeable c){try{if(c!=null)c.close();}catch(Exception ignored){}}
 public void onDestroy(){
  live=false;code="";close(listener);close(client);close(local);timer.shutdownNow();status="已停止";super.onDestroy();
 }
 String b64(byte[] v){return Base64.getEncoder().encodeToString(v);}
 void serve(){
  try{
   ConnectivityManager cm=getSystemService(ConnectivityManager.class);
   Network net=cm.getActiveNetwork();
   if(net==null||!cm.getNetworkCapabilities(net).hasTransport(NetworkCapabilities.TRANSPORT_WIFI))throw new IOException("请连接 Wi-Fi");
   LinkAddress lan=null;
   for(LinkAddress a:cm.getLinkProperties(net).getLinkAddresses())
    if(a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress())lan=a;
   if(lan==null)throw new IOException("需要私有 IPv4 地址");
   InetAddress ip=lan.getAddress();
   int prefix=lan.getPrefixLength();
   KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
   if(!ks.containsAlias("link")){
    KeyPairGenerator gen=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
    gen.initialize(new KeyGenParameterSpec.Builder("link",KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
     .setDigests("SHA-256","SHA-384","SHA-512").build());gen.generateKeyPair();
   }
   KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(ks,null);
   SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(km.getKeyManagers(),null,null);
   SharedPreferences p=getSharedPreferences("auth",0);
   byte[] secret=new byte[32];
   if(!p.contains("key")){rng.nextBytes(secret);p.edit().putString("key",b64(secret)).commit();}
   else secret=Base64.getDecoder().decode(p.getString("key",""));
   String addr=ip.getHostAddress();
   try(ServerSocket ss=ctx.getServerSocketFactory().createServerSocket(48217,3,ip)){
    listener=ss;if(!live)return;
    code="L1|"+addr+"|"+b64(MessageDigest.getInstance("SHA-256").digest(ks.getCertificate("link").getEncoded()))+"|"+b64(secret);
    update("等待 iPhone · "+addr);
    while(live){
     try(Socket s=ss.accept()){
      client=s;if(!live)return;
      byte[] peer=s.getInetAddress().getAddress(),self=ip.getAddress();
      if(peer.length!=4||!net.equals(cm.getActiveNetwork()))continue;
      boolean ok=true;
      for(int j=0;j<prefix;j++)if(((peer[j/8]^self[j/8])&(128>>(j%8)))!=0)ok=false;
      if(!ok)continue;
      s.setSoTimeout(5000);s.setTcpNoDelay(true);
      DataInputStream in=new DataInputStream(s.getInputStream());
      byte[] key=new byte[32];in.readFully(key);
      if(!MessageDigest.isEqual(key,secret)||!live)continue;
      int quality=in.readUnsignedByte();
      s.setSoTimeout(18000);update("已认证 · 等待 Root 服务");
      relay(s,in,quality);
     }catch(Exception e){update("等待重连 · "+e.getClass().getSimpleName());}
    }
   }
  }catch(Exception e){update("启动失败，请停止后重试 · "+e.getMessage());}
 }
 LocalSocket accept(LocalServerSocket server)throws IOException{
  LocalSocket s=server.accept();
  if(s.getPeerCredentials().getUid()!=0){s.close();throw new IOException();}
  return s;
 }
 void relay(Socket s,DataInputStream in,int q)throws Exception{
  String id=String.format(Locale.ROOT,"%08x",rng.nextInt()&0x7fffffff);
  File jar=new File(getFilesDir(),"server.jar");
  Files.deleteIfExists(jar.toPath());
  try(InputStream asset=getAssets().open("server.jar")){Files.copy(asset,jar.toPath());}
  if(!jar.setReadOnly())throw new IOException();
  String preset=q==0?"max_size=1280 max_fps=30 video_bit_rate=3500000":"max_size=1920 max_fps=60 video_bit_rate=8000000";
  try(LocalServerSocket server=new LocalServerSocket("scrcpy_"+id)){
   local=server;
   if(!live)return;
   Process proc=new ProcessBuilder("su","-c","CLASSPATH="+jar.getAbsolutePath()+" /system/bin/app_process / com.genymobile.scrcpy.Server 5.1 scid="+id+" audio=false send_device_meta=false send_dummy_byte=false clipboard_autosync=false keep_active=true "+preset)
    .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
   ScheduledFuture<?> limit=timer.schedule(()->{close(server);close(s);proc.destroy();},40,TimeUnit.SECONDS);
   try(LocalSocket video=accept(server);LocalSocket control=accept(server)){
    limit.cancel(false);update("正在控制 · "+s.getInetAddress().getHostAddress());
    new Thread(()->{
     try{byte[] buf=new byte[32768];int n;InputStream v=video.getInputStream();OutputStream out=s.getOutputStream();
      while((n=v.read(buf))>0)out.write(buf,0,n);
     }catch(IOException ignored){}finally{close(s);}
    }).start();
    DataOutputStream d=new DataOutputStream(control.getOutputStream());
    try{
     while(live){
      if(!Controls.forward(in,d))break;
     }
    }finally{d.writeByte(10);d.writeBoolean(true);}
   }finally{limit.cancel(false);close(s);update("等待重连");}
  }
 }
}
