import com.android.apksig.*;
import java.util.*;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
class Sign {
 public static void main(String[] a)throws Exception{
  char[] p="android".toCharArray();
  KeyStore k=KeyStore.getInstance(new File("debug.p12"),p);
  var s=new ApkSigner.SignerConfig.Builder("dev",(PrivateKey)k.getKey("dev",p),List.of((X509Certificate)k.getCertificate("dev"))).build();
  File f=new File("LuLink-0.1.1.apk");
  new ApkSigner.Builder(List.of(s)).setInputApk(new File("base.apk")).setOutputApk(f).build().sign();
  if(!new ApkVerifier.Builder(f).build().verify().isVerified()) throw new Exception("signature");
 }
}
