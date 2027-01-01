package dev.luqi.link;
import java.io.*;
import java.util.HexFormat;
class Test{
 static void test(String in,String expected)throws Exception{
  var hex=HexFormat.of();
  var b=new ByteArrayOutputStream();
  var ok=Controls.forward(new DataInputStream(new ByteArrayInputStream(hex.parseHex(in))),new DataOutputStream(b));
  if(ok!=(expected!=null)||!hex.formatHex(b.toByteArray()).equals(ok?expected:""))throw new AssertionError(in);
 }
 public static void main(String[] a)throws Exception{
  Rule r=new Rule();
  if(!r.accept("a",1)||r.accept("a",30000)||!r.accept("a",30001))throw new AssertionError("duplicate");
  if(!Rule.blocked("com.ss.android.lark")||!Rule.blocked("dev.luqi.link")||Rule.blocked("com.example.chat"))throw new AssertionError("source");
  if(!Rule.sensitive("验证码")||!Rule.sensitive("OTP")||!Rule.sensitive("123456")||Rule.sensitive("快递已送达"))throw new AssertionError("privacy");
  if(!Rule.current(true,"a","a","b","b",1)||Rule.current(false,"a","a","b","b",1)||
    Rule.current(true,"a","c","b","b",1)||Rule.current(true,"a","a","b","c",1)||
    Rule.current(true,"a","a","b","b",60001))throw new AssertionError("stale");
  if(!Hotspot.candidate("ap0")||!Hotspot.candidate("wlan1")||Hotspot.candidate("rmnet0")||Hotspot.candidate("tun0"))throw new AssertionError();
  Hotspot.parse("192.168.43.1");for(String ip:new String[]{"127.0.0.1","0.0.0.0","8.8.8.8","example.org","10.0.0.999"}){try{Hotspot.parse(ip);throw new AssertionError(ip);}catch(Exception expected){}}
  System.out.println("hotspot address validation passed");
  StringBuilder events=new StringBuilder();
  Controls.Input input=new Controls.Input(){
   public void key(int k){events.append("K"+k);}
   public void touch(int a,int x,int y,int w,int h){events.append("T"+a+","+x+","+y);}
  };
  for(String hex:new String[]{"0003","0004","00bb","02000001000204380780","02020005000604380780","02010007000804380780","00e0","0042","0052","030003313233","0a00","02000438000104380780","11"}){
   DataInputStream in=new DataInputStream(new ByteArrayInputStream(HexFormat.of().parseHex(hex)));
   Controls.accessible(in.readUnsignedByte(),in,input);
  }
  if(!events.toString().equals("K3K4K187T0,1,2T2,5,6T1,7,8"))throw new AssertionError(events);
  System.out.println("Authenticated gesture and key routing passed");
  Changes change=new Changes();
  if(change.take("wifi1:30000",0)||!change.take("wifi1:30000",3000))throw new AssertionError();
  change.finish("wifi1:30000",true);
  if(change.take("wifi1:30000",9000)||change.take("wifi2:30000",11000)||!change.take("wifi2:30000",14000))throw new AssertionError();
  change.finish("wifi2:30000",false);
  if(change.take("wifi2:30000",20000)||!change.take("wifi2:30000",45000))throw new AssertionError();
  change.finish("wifi2:30000",true);
  if(change.take("wifi2:40000",47000)||!change.take("wifi2:40000",50000))throw new AssertionError();
  System.out.println("network and port change tests passed");
  var bytes=new ByteArrayOutputStream();
  VideoPipe pipe=new VideoPipe(bytes);
  pipe.pulse(7);
  String frames="68323634"+"800000000000043800000780"+"400000000000000000000002aabb"+"200000000000000100000001cc";
  try{pipe.pump(new ByteArrayInputStream(HexFormat.of().parseHex(frames)));throw new AssertionError();}
  catch(EOFException expected){}
  pipe.pulse(5);
  if(!HexFormat.of().formatHex(bytes.toByteArray()).equals(frames+"4c554c4b0000000500000001"))throw new AssertionError();
  System.out.println("session, config, frame and heartbeat passed");
  test("0a00","0a00");test("0a01","0a01");test("ff","");
  test("0003","00000000000300000000000000000001000000030000000000000000");
  test("02000001000204380780","0200fffffffffffffffe000000010000000204380780ffff0000000000000000");
  test("02000438000204380780",null);test("001a",null);test("09",null);
  test("11","11");test("00e0","0000000000e000000000000000000001000000e00000000000000000");
  String key66="00000000004200000000000000000001000000420000000000000000";
  test("0042",key66);
  test("0052","00000000005200000000000000000001000000520000000000000000");
  test("030003313233","0100000003313233");
  test("030000",null);test("030041",null);test("0300010a",null);
  var routed=new ByteArrayOutputStream();
  var nav=new StringBuilder();
  Controls.Input sink=new Controls.Input(){
   public void key(int k){nav.append("K"+k);}
   public void touch(int a,int x,int y,int w,int h){}
  };
  for(String hex:new String[]{"0003","0042","030003313233"})
   Controls.forward(new DataInputStream(new ByteArrayInputStream(HexFormat.of().parseHex(hex))),new DataOutputStream(routed),sink);
  if(!nav.toString().equals("K3")||!HexFormat.of().formatHex(routed.toByteArray()).equals(key66+"0100000003313233"))throw new AssertionError("unlock routing");
  System.out.println("unlock key, text and accessibility routing passed");
  int[] rates={30,60,30,60,120,144,185};for(int q=0;q<rates.length;q++)if(!Controls.preset(q).contains("max_fps="+rates[q]+" "))throw new AssertionError();
  if(!Peer.allowed(2000,42,2000,42)||!Peer.allowed(0,42,0,42)||Peer.allowed(2000,42,2000,43)||Peer.allowed(10123,42,10123,42)||Peer.allowed(0,42,2000,42)||Peer.allowed(0,0,0,0))throw new AssertionError("peer identity");
  System.out.println("6 peer tests passed");
  System.out.println("10 controls and 7 profiles passed");
 }
}
