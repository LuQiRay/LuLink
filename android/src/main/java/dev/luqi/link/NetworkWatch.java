package dev.luqi.link;
import android.content.*;
import android.net.*;
import android.net.nsd.*;
import android.os.*;
import java.util.concurrent.*;
import java.io.*;
import java.util.*;


final class NetworkWatch {
 final Host service;
 final NsdManager nsd;
 final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
 final ExecutorService sender=Executors.newSingleThreadExecutor();
 final Changes changes=new Changes();
 static volatile String summary="等待监测";
 volatile boolean closed;
 volatile String ip="";
 volatile String net="";
 volatile String pair="",connect="",pairName="",connectName="";
 volatile String oldAddress="";
 final Discovery pairing=new Discovery(true),debug=new Discovery(false);
 NetworkWatch(Host h){service=h;nsd=h.getSystemService(NsdManager.class);}
 class Discovery implements NsdManager.DiscoveryListener {
  final boolean p;
  Discovery(boolean p){this.p=p;}
  public void onDiscoveryStarted(String t){}
  public void onDiscoveryStopped(String t){}
  public void onStartDiscoveryFailed(String t,int e){}
  public void onStopDiscoveryFailed(String t,int e){}
  public void onServiceLost(NsdServiceInfo i){
   if(p&&i.getServiceName().equals(pairName))pair="";
   if(!p&&i.getServiceName().equals(connectName))connect="";
  }
  public void onServiceFound(NsdServiceInfo i){
   if(closed)return;
   try{nsd.resolveService(i,new NsdManager.ResolveListener(){
    public void onResolveFailed(NsdServiceInfo s,int e){}
    public void onServiceResolved(NsdServiceInfo s){
     if(closed||ip.isEmpty())return;
     boolean own=false;
     if(Build.VERSION.SDK_INT>=34){
      for(java.net.InetAddress host:s.getHostAddresses())if(ip.equals(host.getHostAddress()))own=true;
     }else own=s.getHost()!=null&&ip.equals(s.getHost().getHostAddress());
     if(!own)return;
     if(p){pairName=s.getServiceName();pair=""+s.getPort();}
     else{connectName=s.getServiceName();connect=""+s.getPort();}
    }
   });}catch(Exception ignored){}
  }
  void stop(){try{nsd.stopServiceDiscovery(this);}catch(Exception ignored){}}
  void start(){try{nsd.discoverServices(p?"_adb-tls-pairing._tcp":"_adb-tls-connect._tcp",NsdManager.PROTOCOL_DNS_SD,this);}catch(Exception ignored){}}
 }
 void start(){worker.scheduleWithFixedDelay(()->{try{poll();}catch(Exception ex){summary="监测异常 · "+ex.getClass().getSimpleName();}},0,3,TimeUnit.SECONDS);}
 void close(){closed=true;pairing.stop();debug.stop();worker.shutdownNow();sender.shutdownNow();summary="监测已停止";}
 static String readPort(){
  try{
   java.lang.Process proc=new ProcessBuilder("/system/bin/getprop","service.adb.tls.port").start();
   try(BufferedReader in=new BufferedReader(new InputStreamReader(proc.getInputStream()))){
    int value=Integer.parseInt(in.readLine().trim());
    if(value>0&&value<65536)return ""+value;
   }
  }catch(Exception ignored){}
  return "";
 }
 static String value(String s){return s.isEmpty()?"未检测到":s;}
 void poll(){
  ConnectivityManager cm=service.getSystemService(ConnectivityManager.class);
  Network n=cm.getActiveNetwork();LinkAddress a=Host.addressOf(cm,n);
  if(a==null)for(Network candidate:cm.getAllNetworks()){
   a=Host.addressOf(cm,candidate);if(a!=null){n=candidate;break;}
  }
  String addr=a==null?"":a.getAddress().getHostAddress();
  boolean ap=!service.hotspot.isEmpty();
  if(ap)addr=Hotspot.present(service.hotspot)?service.hotspot:"";
  String id=addr.isEmpty()?"":(ap?"AP":n.toString())+"/"+addr;
  if(ap&&!Host.address.isEmpty()&&!Host.address.equals(addr))service.rebind();
  if(!net.equals(id)){
   net=id;ip=addr;pair="";connect="";pairing.stop();debug.stop();
   if(!addr.isEmpty()){debug.start();pairing.start();}
  }
  Network bound=service.bound;
  if(bound!=null&&(!bound.equals(n)||!Host.address.equals(addr)))service.rebind();
  String port=addr.isEmpty()?"":readPort();
  if(port.isEmpty())port=connect;
  String direct=Host.address.isEmpty()?"未监听":Host.address+":48217";
  String state=ap?(addr.isEmpty()?"热点地址不可用":"热点地址可用"):(addr.isEmpty()?"Wi-Fi 已断开":"Wi-Fi 已连接");
  String endpoint=value(addr)+" · ADB "+value(port);
  summary=state+" · "+endpoint+"\n临时配对端口 "+value(pair);
  String signature=id+"|"+port+"|"+pair+"|"+direct;
  long now=SystemClock.elapsedRealtime();
  String config=Feishu.prefs(service).getString("iv","");
  String event=signature+config;
  if(config.isEmpty()||closed||!changes.take(event,now))return;
  final String info=summary;
  sender.execute(()->{
   boolean ok=false;
   try{
    if(!closed&&config.equals(Feishu.prefs(service).getString("iv","")))
     ok=Feishu.post(service,message(service,info,direct,oldAddress,false),config);
    if(ok)oldAddress=endpoint;
   }finally{changes.finish(event,ok);}
  });
 }
 static org.json.JSONObject message(Context c,String info,String direct,String old,boolean test){
  int pct=c.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
  String screen=(c.getSystemService(PowerManager.class).isInteractive()?"亮屏":"息屏")+" · "+
   (c.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()?"已锁定":"未锁定");
  try{return Cards.network(info,direct,old,Build.MODEL+" / Android "+Build.VERSION.RELEASE,pct<0?"未知":pct+"%",screen,System.currentTimeMillis(),test);}
  catch(Exception e){Feishu.result="卡片生成失败";return null;}
 }
}
