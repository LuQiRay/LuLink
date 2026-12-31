package dev.luqi.link;
import java.io.*;

// Serialize status messages only at scrcpy packet boundaries.
final class VideoPipe {
 private final DataOutputStream out;
 private boolean ready;
 private int frames;
 VideoPipe(OutputStream network){out=new DataOutputStream(network);}
 synchronized void pulse(int flags)throws IOException{
  if(!ready)return;
  out.writeInt(0x4c554c4b);
  out.writeInt(flags);
  out.writeInt(frames);
  out.flush();
 }
 void pump(InputStream stream)throws IOException{
  DataInputStream in=new DataInputStream(stream);
  int codec=in.readInt();
  synchronized(this){out.writeInt(codec);ready=true;}
  byte[] data=new byte[65536];
  for(;;){
   long stamp=in.readLong();
   int n=in.readInt();
   int length=stamp<0?0:n;
   if(length<0||length>8388608)throw new IOException("异常视频帧长度");
   if(length>data.length)data=new byte[length];
   in.readFully(data,0,length);
   synchronized(this){
    out.writeLong(stamp);
    out.writeInt(n);
    out.write(data,0,length);
    out.flush();
    if(stamp>=0&&(stamp&(1L<<62))==0)frames++;
   }
  }
 }
}
