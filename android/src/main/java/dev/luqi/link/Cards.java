package dev.luqi.link;
import org.json.*;
import java.util.Date;
import java.util.Locale;
import java.text.SimpleDateFormat;

final class Cards {
 static String date(long stamp){
  return new SimpleDateFormat("MM-dd  HH:mm:ss",Locale.CHINA).format(new Date(stamp));
 }
 static JSONObject plain(String value)throws JSONException{
  return new JSONObject().put("tag","plain_text").put("content",value);
 }
 static JSONObject line(String value)throws JSONException{
  return new JSONObject().put("tag","div").put("text",plain(value));
 }
 static JSONObject field(String value)throws JSONException{
  return new JSONObject().put("is_short",true).put("text",plain(value));
 }
 static JSONObject note(String value)throws JSONException{
  return new JSONObject().put("tag","note").put("elements",new JSONArray().put(plain(value)));
 }
 static JSONObject card(String title,String color,JSONArray rows)throws JSONException{
  JSONObject card=new JSONObject().put("config",new JSONObject().put("wide_screen_mode",true).put("enable_forward",false))
   .put("header",new JSONObject().put("template",color).put("title",plain(title))).put("elements",rows);
  return new JSONObject().put("msg_type","interactive").put("card",card);
 }
 static JSONObject notice(String app,String title,String text,String model,long time,boolean test)throws JSONException{
  JSONArray rows=new JSONArray();
  if(!title.isEmpty())rows.put(line(title));
  if(!text.isEmpty()&&!text.equals(title))rows.put(line(text));
  if(rows.length()==0)rows.put(line("收到一条新通知 · 内容已隐藏"));
  rows.put(new JSONObject().put("tag","hr")).put(note(model+"    ·    "+date(time)));
  return card("LuLink  /  "+(test?"通知预览":"应用通知")+"    ·    "+app,test?"violet":"blue",rows);
 }
 static JSONObject network(String info,String direct,String previous,String model,String battery,String screen,long when,boolean test)throws JSONException{
  String[] top=info.split("\n",2);
  String[] parts=top[0].split(" · ",3);
  String state=parts[0];
  boolean down=state.contains("断开")||state.contains("不可用")||parts.length<3;
  JSONArray rows=new JSONArray();
  rows.put(line((down?"🟠  ":"🟢  ")+state));
  if(parts.length==3){
   JSONArray fields=new JSONArray()
    .put(field("局域网地址\n"+parts[1]))
    .put(field("ADB 连接端口\n"+parts[2].replaceFirst("^ADB ","")))
    .put(field("临时配对端口\n"+(top.length>1?top[1].replaceFirst("^临时配对端口 ",""):"未检测到")))
    .put(field("LuLink 直连\n"+direct));
   rows.put(new JSONObject().put("tag","div").put("fields",fields));
  }
  if(!previous.isEmpty())rows.put(note("上次连接地址    "+previous));
  rows.put(new JSONObject().put("tag","hr")).put(line("🔋 "+battery+"    ·    "+screen)).put(note(model+"    ·    "+date(when)));
  return card("LuLink  /  "+(test?"网络预览":"网络状态"),test?"violet":down?"orange":"turquoise",rows);
 }
}
