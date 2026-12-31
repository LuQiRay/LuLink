package dev.luqi.link;
import java.util.*;
import java.util.regex.Pattern;
final class Rule {
 private static final Pattern PRIVATE=Pattern.compile("验证码|校验码|动态码|动态口令|一次性密码|安全码|授权码|配对码|登录码|确认码|短信码|认证码|取款码|支付密码|登录确认|密码重置|\\b(otp|2fa|mfa|totp|passcode|password|pin|verification code|security code|login code|one.time code)\\b|(?<![0-9])[0-9]{4,8}(?![0-9])",Pattern.CASE_INSENSITIVE);
 static boolean current(boolean permitted,String gen,String active,String bot,String configured,long age){
  return permitted&&gen.equals(active)&&!bot.isEmpty()&&bot.equals(configured)&&age<=60000;
 }
 static boolean blocked(String pkg){
  return pkg.equals("dev.luqi.link")||pkg.equals("android")||pkg.equals("com.android.systemui")||pkg.startsWith("com.ss.android.lark")||pkg.startsWith("com.larksuite")||pkg.startsWith("com.bytedance.lark")||pkg.equals("com.ss.android.lark.kami");
 }
 static boolean sensitive(String value){return PRIVATE.matcher(value).find();}
 static String limit(String text,int n){return text.codePointCount(0,text.length())<=n?text:text.substring(0,text.offsetByCodePoints(0,n))+"…";}
 private final LinkedHashMap<String,Long> recent=new LinkedHashMap<>();
 synchronized boolean accept(String id,long now){
  recent.entrySet().removeIf(e->now-e.getValue()>=30000);
  if(recent.containsKey(id))return false;
  if(recent.size()>=128)recent.remove(recent.keySet().iterator().next());
  recent.put(id,now);return true;
 }
}
