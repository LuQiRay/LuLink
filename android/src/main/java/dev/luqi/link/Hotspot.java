package dev.luqi.link;
import java.net.*;
import java.util.*;

final class Hotspot {
 static boolean candidate(String name){
  return name.matches("(wlan|ap|swlan|softap|wifi|sap|br_ap|ap_br|bridge|br|wlan_ap)[_0-9-]*");
 }
 static boolean privateIp(InetAddress a){return a instanceof Inet4Address&&a.isSiteLocalAddress();}
 static List<String> options(){
  List<String> result=new ArrayList<>();
  try{
   for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces())){
    if(!candidate(n.getName()))continue;
    for(InterfaceAddress a:n.getInterfaceAddresses()){
     int bits=a.getNetworkPrefixLength();
     if(privateIp(a.getAddress())&&bits>=8&&bits<=30)
      result.add(n.getName()+"  "+a.getAddress().getHostAddress()+"/"+bits);
    }
   }
  }catch(Exception ignored){}
  return result;
 }
 static InetAddress parse(String s)throws Exception{
  if(!s.matches("[0-9]{1,3}([.][0-9]{1,3}){3}"))throw new IllegalArgumentException();
  InetAddress a=InetAddress.getByName(s);
  if(!privateIp(a)||!s.equals(a.getHostAddress()))throw new IllegalArgumentException();
  return a;
 }
 static boolean present(String value){
  try(DatagramSocket socket=new DatagramSocket(null)){
   socket.bind(new InetSocketAddress(parse(value),0));return true;
  }catch(Exception e){return false;}
 }
}
