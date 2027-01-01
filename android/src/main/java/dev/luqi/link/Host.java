package dev.luqi.link;
import android.app.*;
import android.content.*;
import android.net.*;
import android.os.IBinder;

import java.io.*;
import javax.net.ssl.*;
import java.net.*;
import java.security.*;
import java.util.*;

import java.nio.file.Files;
import java.util.concurrent.*;

public class Host extends Service {
 static volatile String status="尚未开启",code="";
 static volatile String error="",address="",lastIssue="";
 static volatile boolean running;
 volatile boolean live=true;
 String stage;
 static String detail(Throwable e){
  StringBuilder b=new StringBuilder();
  for(int i=0;e!=null&&i<3;i++,e=e.getCause()){
   if(i>0)b.append(" → ");
   b.append(e.getClass().getSimpleName());
   if(e.getMessage()!=null)b.append(" · ").append(e.getMessage());
  }
  return b.toString();
 }
 void step(String s){stage=s;update("正在"+s);}
 static boolean wifi(ConnectivityManager cm, Network net){
  if(net==null)return false;
  NetworkCapabilities c=cm.getNetworkCapabilities(net);
  return c!=null&&c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!c.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
 }
 static LinkAddress addressOf(ConnectivityManager cm,Network net){
  if(!wifi(cm,net))return null;
  LinkProperties props=cm.getLinkProperties(net);
  if(props!=null)for(LinkAddress a:props.getLinkAddresses())
   if(a.getAddress() instanceof Inet4Address&&a.getAddress().isSiteLocalAddress()&&a.getPrefixLength()>0)return a;
  return null;
 }
 volatile String hotspot="";
 volatile Network bound;
 volatile boolean changing;
 NetworkWatch watcher;
 void rebind(){
  changing=true;bound=null;code="";address="";
  close(listener);close(client);close(local);
 }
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
  error="";running=true;
  try{hotspot=getSharedPreferences("settings",0).getString("hotspot","");update("准备连接…");watcher=new NetworkWatch(this);watcher.start();
   if(getSharedPreferences("settings",0).getBoolean("monitorOnly",false))update("仅监测无线调试 · 不开放直连端口");
   else new Thread(()->{
    while(live){
     changing=false;serve();
     if(!changing)return;
    }
   }).start();}
  catch(Exception e){error="启动前台服务 · "+detail(e);stopSelf();}
 }
 static void close(Closeable c){try{if(c!=null)c.close();}catch(Exception ignored){}}
 public void onDestroy(){
  live=false;if(watcher!=null)watcher.close();code="";close(listener);close(client);close(local);timer.shutdownNow();address="";status=error.isEmpty()?"已停止":"启动失败";running=false;super.onDestroy();
 }
 String b64(byte[] v){return Base64.getEncoder().encodeToString(v);}
 void serve(){
  try{
   step("查找 Wi-Fi");
   ConnectivityManager cm=getSystemService(ConnectivityManager.class);
   Network net=cm.getActiveNetwork();
   LinkAddress lan=addressOf(cm,net);
   while(live&&!hotspot.isEmpty()&&!Hotspot.present(hotspot)){
    if(!status.startsWith("等待热点"))update("等待热点 · "+hotspot+"，若地址变化请停止并重选");
    Thread.sleep(3000);
   }
   while(live&&hotspot.isEmpty()&&lan==null){
    for(Network n:cm.getAllNetworks()){
     LinkAddress found=addressOf(cm,n);
     if(found!=null){net=n;lan=found;break;}
    }
    if(lan==null){
     if(!status.startsWith("等待 Wi-Fi"))update("等待 Wi-Fi · 需要私有 IPv4");
     Thread.sleep(3000);
    }
   }
   if(!live)return;
   InetAddress ip=hotspot.isEmpty()?lan.getAddress():Hotspot.parse(hotspot);
   int prefix=hotspot.isEmpty()?lan.getPrefixLength():getSharedPreferences("settings",0).getInt("apBits",24);
   step("验证设备证书与 TLS 握手");
   Identity id=Identity.open();
   step("读取配对密钥");
   SharedPreferences p=getSharedPreferences("auth",0);
   byte[] secret=new byte[32];
   if(!p.contains("key")){rng.nextBytes(secret);p.edit().putString("key",b64(secret)).commit();}
   else secret=Base64.getDecoder().decode(p.getString("key",""));
   String addr=ip.getHostAddress();
   step("监听端口 48217");
   try(SSLServerSocket ss=(SSLServerSocket)id.context.getServerSocketFactory().createServerSocket()){
    ss.setEnabledProtocols(Identity.protocols);
    ss.setReuseAddress(true);
    ss.bind(new InetSocketAddress(ip,48217),3);
    address=addr;
    listener=ss;if(!live)return;bound=hotspot.isEmpty()?net:null;
    code="L1|"+addr+"|"+b64(MessageDigest.getInstance("SHA-256").digest(id.cert.getEncoded()))+"|"+b64(secret);
    update("等待 iPhone · "+addr);
    while(live&&!ss.isClosed()){
     stage="接收连接";
     try(SSLSocket s=(SSLSocket)ss.accept()){
      client=s;if(!live)return;
      byte[] peer=s.getInetAddress().getAddress(),self=ip.getAddress();
      if(hotspot.isEmpty()?!lan.equals(addressOf(cm,net)):!Hotspot.present(hotspot))throw new NoRouteToHostException("Wi-Fi 已变化，请重启控制");
      if(peer.length!=4)continue;
      boolean ok=true;
      for(int j=0;j<prefix;j++)if(((peer[j/8]^self[j/8])&(128>>(j%8)))!=0)ok=false;
      if(!ok){lastIssue="设备不在同一 Wi-Fi 子网";continue;}
      stage="TLS 握手";
      s.setSoTimeout(15000);s.setTcpNoDelay(true);
      s.startHandshake();
      stage="配对验证";
      DataInputStream in=new DataInputStream(s.getInputStream());
      byte[] key=new byte[32];in.readFully(key);
      if(!MessageDigest.isEqual(key,secret)||!live)throw new IOException("请重新扫码");
      int quality=in.readUnsignedByte();
      boolean monitor=(quality&128)!=0;
      quality &= 127;
      s.setKeepAlive(true);
      s.setSoTimeout(18000);
      if(quality==127&&!monitor){
       stage="ADB 辅助触控";
       TouchService touch=TouchService.active;
       DataOutputStream ack=new DataOutputStream(s.getOutputStream());
       if(touch==null){ack.writeBytes("NONE");ack.flush();continue;}
       update("正在控制 · ADB 兼容触控");
       try{
        ack.writeBytes("TCH1");ack.flush();
        while(live){
         int op=in.readUnsignedByte();
         if(touch!=TouchService.active)break;
         if(op==255){ack.writeByte(255);ack.flush();continue;}
         if(!Controls.accessible(op,in,touch))break;
        }
       }finally{if(live&&!changing)update("等待 iPhone · "+addr);}
       continue;
      }
      update("已认证 · 等待 Root 服务");
      stage="启动投屏";
      if(quality>6)throw new IOException("未知画质");
      if(quality>=2)s.getOutputStream().write(new byte[]{65,85,84,72});
      android.os.PowerManager.WakeLock lock=getSystemService(android.os.PowerManager.class).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"LuLink:Session");
      lock.acquire();
      android.net.wifi.WifiManager.WifiLock wifiLock=null;
      try{
       try{
        wifiLock=getSystemService(android.net.wifi.WifiManager.class).createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF,"LuLink:Stream");
        wifiLock.acquire();
       }catch(RuntimeException ignored){}
       relay(s,in,quality,monitor);
      }finally{
       if(lock.isHeld())lock.release();
       if(wifiLock!=null&&wifiLock.isHeld())wifiLock.release();
      }
     }catch(NoRouteToHostException e){stage="检查 Wi-Fi";rebind();return;}
     catch(Exception e){if(live&&!changing){lastIssue=stage+" · "+detail(e);update("等待重连 · "+stage);}}
    }
   }
  }catch(Exception e){
   if(live&&!changing){error=stage+" · "+detail(e);code="";stopSelf();}
  }
 }
 LocalSocket accept(LocalServerSocket server,Credentials first)throws IOException{
  LocalSocket socket=server.accept();
  try{
   Credentials c=socket.getPeerCredentials();
   if(first==null)first=c;
   if(!Peer.allowed(c.getUid(),c.getPid(),first.getUid(),first.getPid()))
    throw new IOException("投屏通道身份不符，UID "+c.getUid()+" / PID "+c.getPid());
   return socket;
  }catch(IOException|RuntimeException e){close(socket);throw e;}
 }
 void relay(Socket s,DataInputStream in,int q,boolean monitor)throws Exception{
  String id=String.format(Locale.ROOT,"%08x",rng.nextInt()&0x7fffffff);
  File jar=new File(getFilesDir(),"server.jar");
  Files.deleteIfExists(jar.toPath());
  try(InputStream asset=getAssets().open("server.jar")){Files.copy(asset,jar.toPath());}
  if(!jar.setReadOnly())throw new IOException();
  String preset=Controls.preset(q);
  try(LocalServerSocket server=new LocalServerSocket("scrcpy_"+id)){
   local=server;
   if(!live)return;
   boolean assisted=getSharedPreferences("settings",0).getBoolean("adb",false);
   Process proc=assisted?null:new ProcessBuilder("su","-c","CLASSPATH="+jar.getAbsolutePath()+" /system/bin/app_process / com.genymobile.scrcpy.Server 5.1 scid="+id+" audio=false send_device_meta=false send_dummy_byte=false clipboard_autosync=false keep_active=true "+preset)
    .redirectErrorStream(true).start();
   java.util.concurrent.atomic.AtomicReference<String> problem=new java.util.concurrent.atomic.AtomicReference<>("");
   Thread logs=new Thread(()->{
    if(assisted){
     try(LocalServerSocket bridge=new LocalServerSocket("lulink_adb_v1")){
      update("已认证 · 等待电脑 ADB 助手");
      ScheduledFuture<?> timeout=timer.schedule(()->close(bridge),38,TimeUnit.SECONDS);
      try(LocalSocket pc=accept(bridge,null)){
       pc.getOutputStream().write((id+" "+q+"\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
      }finally{timeout.cancel(false);}
     }catch(Exception e){problem.set("ADB 助手连接失败 · "+detail(e));close(server);}
     return;
    }
    try(BufferedReader lines=new BufferedReader(new InputStreamReader(proc.getInputStream()))){
     String line;
     while((line=lines.readLine())!=null){
      String lower=line.toLowerCase(Locale.ROOT);
      if(lower.contains("inject_events")||lower.contains("injecting input")||lower.contains("inject input"))
       lastIssue="系统限制输入，请启用 LuLink 触控";
      if(lower.contains("error")||lower.contains("exception")||lower.contains("denied")||lower.contains("not found"))
       problem.compareAndSet("",line.substring(0,Math.min(200,line.length())));
     }
     int exit=proc.waitFor();
     problem.compareAndSet("","投屏进程退出，代码 "+exit);
     close(server);
    }catch(Exception ignored){}
   },"LuLink-scrcpy-status");
   logs.start();
   ScheduledFuture<?> limit=timer.schedule(()->{problem.compareAndSet("","投屏进程启动超时");close(server);close(s);if(proc!=null)proc.destroy();},40,TimeUnit.SECONDS);
   stage="连接本机投屏服务";
   try(LocalSocket video=accept(server,null);LocalSocket control=accept(server,video.getPeerCredentials())){
    limit.cancel(false);stage="视频传输";update("正在控制 · "+s.getInetAddress().getHostAddress());
    VideoPipe pipe=new VideoPipe(new BufferedOutputStream(s.getOutputStream(),32768));
    new Thread(()->{
     try{pipe.pump(video.getInputStream());
     }catch(IOException ex){problem.compareAndSet("","视频转发 · "+detail(ex));}finally{close(s);}
    }).start();
    DataOutputStream d=new DataOutputStream(new BufferedOutputStream(control.getOutputStream()));
    BroadcastReceiver screen=new BroadcastReceiver(){
     public void onReceive(Context ctx,Intent intent){
      try{timer.schedule(()->{
       if(live&&client==s&&!s.isClosed())try{synchronized(d){d.writeByte(17);d.flush();}}catch(IOException ignored){}
      },450,TimeUnit.MILLISECONDS);}catch(RejectedExecutionException ignored){}
     }
    };
    IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_USER_PRESENT);
    if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(screen,f);
    try{
     while(live){
      int op=in.readUnsignedByte();
      if(op==255&&monitor){
       int flags=getSystemService(android.os.PowerManager.class).isInteractive()?1:0;
       if(getSystemService(KeyguardManager.class).isKeyguardLocked())flags|=2;
       if(TouchService.active!=null)flags|=4;
       pipe.pulse(flags);
       continue;
      }
      synchronized(d){
       if(!Controls.handle(op,in,d,getSystemService(KeyguardManager.class).isKeyguardLocked()?null:TouchService.active))break;
       d.flush();
      }
     }
    }finally{unregisterReceiver(screen);synchronized(d){d.writeByte(10);d.writeBoolean(true);d.flush();}}
   }catch(IOException e){
    logs.join(250);
    if(!problem.get().isEmpty())throw new IOException(problem.get(),e);
    throw e;
   }finally{limit.cancel(false);close(s);update("等待重连");}
  }
 }
}
