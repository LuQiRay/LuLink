package dev.luqi.link;
import java.io.*;
final class Controls {
 static boolean forward(DataInputStream in,DataOutputStream d)throws IOException{
      int op=in.readUnsignedByte();
      if(op==255)return true;
      if(op==10){d.writeByte(10);d.writeBoolean(in.readBoolean());}
      else if(op==0){
       int k=in.readUnsignedByte();if(k!=3&&k!=4&&k!=187)return false;
       for(int a=0;a<2;a++){d.writeByte(0);d.writeByte(a);d.writeInt(k);d.writeLong(0);}
      }else if(op==2){
       int a=in.readUnsignedByte(),x=in.readUnsignedShort(),y=in.readUnsignedShort(),w=in.readUnsignedShort(),h=in.readUnsignedShort();
       if(a>2||x>=w||y>=h||w>4096||h>4096)return false;
       d.writeByte(2);d.writeByte(a);d.writeLong(-1);d.writeInt(x);d.writeInt(y);d.writeShort(w);d.writeShort(h);d.writeShort(a==1?0:65535);d.writeLong(0);
      }else return false;
      return true;
 }
}
