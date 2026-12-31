package dev.luqi.link;
import android.content.*;

import android.security.keystore.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;
import java.util.Base64;

final class Feishu {
 static volatile String result="";
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("bot",0);}
 static synchronized SecretKey key()throws Exception{
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  if(ks.containsAlias("bot"))return (SecretKey)ks.getKey("bot",null);
  KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
  g.init(new KeyGenParameterSpec.Builder("bot",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
  return g.generateKey();
 }
 static void save(Context c,String url,String sign)throws Exception{
  if(!url.matches("https://open[.]feishu[.]cn/open-apis/bot/v2/hook/[a-zA-Z0-9_-]{12,128}"))throw new IllegalArgumentException();
  Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");aes.init(Cipher.ENCRYPT_MODE,key());
  String data=Base64.getEncoder().encodeToString(aes.doFinal((url+"\n"+sign).getBytes(StandardCharsets.UTF_8)));
  Notices.disable(c);
  prefs(c).edit().putString("iv",Base64.getEncoder().encodeToString(aes.getIV())).putString("data",data).apply();
 }
 static String sign(String time,String secret)throws Exception{
  Mac mac=Mac.getInstance("HmacSHA256");
  mac.init(new SecretKeySpec((time+"\n"+secret).getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
  return Base64.getEncoder().encodeToString(mac.doFinal());
 }
 static boolean post(Context context,JSONObject msg){
  return post(context,msg,prefs(context).getString("iv",""));
 }
 static boolean post(Context context,JSONObject msg,String expected){
  if(msg==null)return false;
  HttpsURLConnection con=null;
  try{
   SharedPreferences p=prefs(context);
   if(!p.contains("data")||!expected.equals(p.getString("iv","")))return false;
   Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");
   aes.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.getDecoder().decode(p.getString("iv",""))));
   String[] auth=new String(aes.doFinal(Base64.getDecoder().decode(p.getString("data",""))),StandardCharsets.UTF_8).split("\n",2);

   if(auth.length==2&&!auth[1].isEmpty()){
    String time=String.valueOf(System.currentTimeMillis()/1000);
    msg.put("timestamp",time).put("sign",sign(time,auth[1]));
   }
   con=(HttpsURLConnection)new URL(auth[0]).openConnection();con.setInstanceFollowRedirects(false);
   con.setRequestMethod("POST");con.setConnectTimeout(6000);con.setReadTimeout(6000);
   con.setRequestProperty("Content-Type","application/json; charset=utf-8");con.setDoOutput(true);
   try(OutputStream out=con.getOutputStream()){out.write(msg.toString().getBytes(StandardCharsets.UTF_8));}
   if(con.getResponseCode()!=200){result="HTTP "+con.getResponseCode();return false;}
   try(BufferedReader in=new BufferedReader(new InputStreamReader(con.getInputStream()))){
    StringBuilder response=new StringBuilder();String line;
    while((line=in.readLine())!=null&&response.length()<16384)response.append(line);
    JSONObject json=new JSONObject(response.toString());
    int code=json.optInt("code",json.optInt("StatusCode",-1));
    result=code==0?"发送成功":"飞书返回 "+code;
    return code==0;
   }
  }catch(Exception e){result="发送失败 · "+e.getClass().getSimpleName();return false;}
  finally{if(con!=null)con.disconnect();}
 }
}
