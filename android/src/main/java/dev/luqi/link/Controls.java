package dev.luqi.link;
import java.io.*;
final class Controls {
 static boolean forward(DataInputStream in,DataOutputStream d)throws IOException{
      return forward(in,d,null);
 }
 interface Input{
    void key(int k);
    void touch(int a,int x,int y,int w,int h);
 }
 static boolean forward(DataInputStream in,DataOutputStream d,Input input)throws IOException{
      return handle(in.readUnsignedByte(),in,d,input);
 }
 static boolean accessible(int op,DataInputStream in,Input input)throws IOException{
  if(input==null)return false;
  if(op==0){
   int key=in.readUnsignedByte();
   if(key!=3&&key!=4&&key!=187)return false;
   input.key(key);return true;
  }
  if(op!=2)return false;
  int a=in.readUnsignedByte(),x=in.readUnsignedShort(),y=in.readUnsignedShort(),w=in.readUnsignedShort(),h=in.readUnsignedShort();
  if(a>2||x>=w||y>=h||w>4096||h>4096)return false;
  input.touch(a,x,y,w,h);return true;
 }
 static String preset(int q){
    int[] rates={30,60,30,60,120,144,185};
    int[] bits={3500,8000,3500,8000,16000,20000,26000};
    return "max_size="+(rates[q]==30?1280:1920)+" max_fps="+rates[q]+" video_bit_rate="+bits[q]*1000;
 }
 static boolean handle(int op,DataInputStream in,DataOutputStream d,Input input)throws IOException{
      if(op==255)return true;
      if(op==17){d.writeByte(17);return true;}
      if(op==10){d.writeByte(10);d.writeBoolean(in.readBoolean());}
      else if(op==0){
       int k=in.readUnsignedByte();if(k!=3&&k!=4&&k!=187&&k!=224)return false;
       if(input!=null&&k!=224){input.key(k);return true;}
       for(int a=0;a<2;a++){d.writeByte(0);d.writeByte(a);d.writeInt(k);d.writeLong(0);}
      }else if(op==2){
       int a=in.readUnsignedByte(),x=in.readUnsignedShort(),y=in.readUnsignedShort(),w=in.readUnsignedShort(),h=in.readUnsignedShort();
       if(a>2||x>=w||y>=h||w>4096||h>4096)return false;
       if(input!=null){input.touch(a,x,y,w,h);return true;}
       d.writeByte(2);d.writeByte(a);d.writeLong(-2);d.writeInt(x);d.writeInt(y);d.writeShort(w);d.writeShort(h);d.writeShort(a==1?0:65535);d.writeLong(0);
      }else return false;
      return true;
 }
}
