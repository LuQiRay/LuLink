package dev.luqi.link;
import android.accessibilityservice.*;
import android.graphics.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.os.SystemClock;
import android.app.KeyguardManager;

public class TouchService extends AccessibilityService implements Controls.Input {
 static volatile TouchService active;
 private Path path;
 private long start;
 private int points;
 protected void onServiceConnected(){active=this;}
 public void onDestroy(){if(active==this)active=null;super.onDestroy();}
 public void onAccessibilityEvent(AccessibilityEvent e){}
 public void onInterrupt(){}
 private boolean locked(){return getSystemService(KeyguardManager.class).isKeyguardLocked();}
 public void key(int k){
  if(locked())return;
  int action=k==3?GLOBAL_ACTION_HOME:k==4?GLOBAL_ACTION_BACK:k==187?GLOBAL_ACTION_RECENTS:0;
  if(action!=0&&!performGlobalAction(action))Host.lastIssue="系统拒绝导航操作";
 }
 public void touch(int a,int x,int y,int w,int h){
  if(locked()){path=null;return;}
  Rect r=getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
  if((w>h)!=(r.width()>r.height())){path=null;return;}
  float px=x*(float)r.width()/w,py=y*(float)r.height()/h;
  long now=SystemClock.uptimeMillis();
  if(a==0){path=new Path();path.moveTo(px,py);start=now;points=0;return;}
  if(path==null)return;
  if(points++<2048||a==1)path.lineTo(px,py);
  if(a==1){
   long ms=Math.max(45,Math.min(5000,now-start));
   GestureDescription.StrokeDescription stroke=new GestureDescription.StrokeDescription(path,0,ms);
   path=null;
   if(!dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(),null,null))
     Host.lastIssue="系统拒绝触控，请检查无障碍服务";
  }
 }
}
