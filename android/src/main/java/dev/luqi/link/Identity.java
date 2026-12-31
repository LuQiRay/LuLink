package dev.luqi.link;

import android.security.keystore.*;
import java.net.Socket;
import java.security.*;
import java.security.cert.X509Certificate;
import javax.net.ssl.*;

final class Identity extends X509ExtendedKeyManager {
    final PrivateKey key;
    final X509Certificate cert;
    final SSLContext context;

    static Identity open() throws Exception {
        try { return new Identity("link","EC"); }
        catch (GeneralSecurityException | ProviderException e) {
            return new Identity("link-rsa","RSA");
        }
    }
    private Identity(String alias,String type) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if(!store.containsAlias(alias)){
            KeyPairGenerator gen=KeyPairGenerator.getInstance(type,"AndroidKeyStore");
            KeyGenParameterSpec.Builder b=new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setDigests("SHA-256","SHA-384","SHA-512");
            if(type.equals("RSA"))b.setKeySize(2048).setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,KeyProperties.SIGNATURE_PADDING_RSA_PSS);
            else b.setAlgorithmParameterSpec(new java.security.spec.ECGenParameterSpec("secp256r1"));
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
