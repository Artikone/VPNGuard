package com.vpnguard.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import android.util.AtomicFile;

final class ConfigStore {
    private static final String ALIAS="vpnguard_config_v1";
    private static final int LIMIT=128*1024;
    private static javax.crypto.SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (javax.crypto.SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }
    private static AtomicFile file(Context c){return new AtomicFile(new File(c.getFilesDir(),"vpn-config.enc"));}
    static boolean exists(Context c){return file(c).getBaseFile().exists();}
    static byte[] readLimited(InputStream in)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;
        while((n=in.read(b))!=-1){if(out.size()+n>LIMIT)throw new IOException("File too large");out.write(b,0,n);}return out.toByteArray();
    }
    static void save(Context c,byte[] raw)throws Exception {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        byte[] iv=cipher.getIV(), encrypted=cipher.doFinal(raw);AtomicFile f=file(c);FileOutputStream o=f.startWrite();
        try{o.write(iv.length);o.write(iv);o.write(encrypted);f.finishWrite(o);}catch(Exception e){f.failWrite(o);throw e;}
    }
    static byte[] load(Context c)throws Exception {
        try(DataInputStream in=new DataInputStream(file(c).openRead())){
            int n=in.readUnsignedByte();if(n!=12)throw new IOException("Invalid IV");byte[] iv=new byte[n];in.readFully(iv);
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int m;
            while((m=in.read(b))!=-1){if(out.size()+m>LIMIT+32)throw new IOException("File too large");out.write(b,0,m);}
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));return cipher.doFinal(out.toByteArray());
        }
    }
    static void delete(Context c){file(c).delete();}
}
