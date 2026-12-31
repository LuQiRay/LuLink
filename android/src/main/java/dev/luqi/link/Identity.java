package dev.luqi.link;

import android.security.keystore.*;
import java.net.*;
import java.util.concurrent.*;
import java.security.cert.CertificateException;
import java.security.*;
import java.security.cert.X509Certificate;
import javax.net.ssl.*;

final class Identity extends X509ExtendedKeyManager {
    final PrivateKey key;
    final X509Certificate cert;
    final SSLContext context;

    static final String[] protocols={"TLSv1.2"};
    static Identity open() throws Exception {
        Identity id=new Identity("link-tls-ec-v2","EC");
        id.check();
        return id;
    }
    // Test the actual AndroidKeyStore signing path without exposing a LAN socket.
    private void check() throws Exception {
        X509TrustManager pin=new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[]{cert};}
            public void checkClientTrusted(X509Certificate[] c,String t)throws CertificateException{throw new CertificateException();}
            public void checkServerTrusted(X509Certificate[] c,String t)throws CertificateException{
                if(c==null||c.length==0||!cert.equals(c[0]))throw new CertificateException("设备证书不一致");
            }
        };
        SSLContext test=SSLContext.getInstance("TLS");
        test.init(null,new TrustManager[]{pin},null);
        InetAddress loop=InetAddress.getLoopbackAddress();
        try(SSLServerSocket server=(SSLServerSocket)context.getServerSocketFactory().createServerSocket(0,1,loop)){
            server.setEnabledProtocols(protocols);
            server.setSoTimeout(4500);
            FutureTask<Boolean> task=new FutureTask<>(()->{
                try(SSLSocket socket=(SSLSocket)test.getSocketFactory().createSocket(loop,server.getLocalPort())){
                    socket.setEnabledProtocols(protocols);
                    socket.setSoTimeout(4500);
                    socket.startHandshake();
                    return socket.getInputStream().read()==1;
                }
            });
            new Thread(task,"LuLink-TLS-test").start();
            try(SSLSocket peer=(SSLSocket)server.accept()){
                peer.setSoTimeout(4500);
                peer.startHandshake();
                peer.getOutputStream().write(1);
                if(!task.get(5,TimeUnit.SECONDS))throw new SSLException("回环通信失败");
            }
        }
    }
    private Identity(String alias,String type) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if(!store.containsAlias(alias)){
            KeyPairGenerator gen=KeyPairGenerator.getInstance(type,"AndroidKeyStore");
            KeyGenParameterSpec.Builder b=new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_NONE,"SHA-256","SHA-384","SHA-512");
            b.setAlgorithmParameterSpec(new java.security.spec.ECGenParameterSpec("secp256r1"));
            gen.initialize(b.build());
            gen.generateKeyPair();
        }
        key=(PrivateKey)store.getKey(alias,null);
        cert=(X509Certificate)store.getCertificate(alias);
        if(key==null||cert==null)throw new KeyStoreException("无法读取证书");
        context=SSLContext.getInstance("TLS");
        context.init(new KeyManager[]{this},null,null);
    }
    public String chooseServerAlias(String t,Principal[] p,Socket s){return key.getAlgorithm().equalsIgnoreCase(t)?"host":null;}
    public String chooseEngineServerAlias(String t,Principal[] p,SSLEngine e){return chooseServerAlias(t,p,null);}
    public String[] getServerAliases(String t,Principal[] p){return chooseServerAlias(t,p,null)==null?null:new String[]{"host"};}
    public String[] getClientAliases(String t,Principal[] p){return null;}
    public String chooseClientAlias(String[] t,Principal[] p,Socket s){return null;}
    public PrivateKey getPrivateKey(String a){return "host".equals(a)?key:null;}
    public X509Certificate[] getCertificateChain(String a){return "host".equals(a)?new X509Certificate[]{cert}:null;}
}
