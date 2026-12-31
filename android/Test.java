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
  test("0a00","0a00");test("0a01","0a01");test("ff","");
  test("0003","00000000000300000000000000000001000000030000000000000000");
  test("02000001000204380780","0200ffffffffffffffff000000010000000204380780ffff0000000000000000");
  test("02000438000204380780",null);test("001a",null);test("09",null);
  System.out.println("8 controls passed");
 }
}
