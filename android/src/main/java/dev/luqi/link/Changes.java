package dev.luqi.link;

// Debounce DHCP/port churn. Only the latest stable sample is retried when offline.
final class Changes {
 private String last=null,sent=null;
 private long deadline;
 private boolean pending;
 synchronized boolean take(String sample,long now){
  if(!sample.equals(last)){last=sample;deadline=now+1800;}
  if(pending||sample.equals(sent)||now<deadline)return false;
  pending=true;deadline=now+30000;return true;
 }
 synchronized void finish(String sample,boolean ok){
  if(ok)sent=sample;
  pending=false;
 }
}
