package in.rathik.nativeapp;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores only a server-issued bearer, encrypted with this installation's Android Keystore key. */
final class SessionStore {
    private static final String ALIAS = "rathik_session_key_v1";
    private final SharedPreferences prefs;
    SessionStore(Context c){prefs=c.getSharedPreferences("rathik_session_v1",Context.MODE_PRIVATE);}
    private SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256).build());
        return g.generateKey();
    }
    synchronized void save(String token) throws Exception {
        if(!token.matches("[a-fA-F0-9]{64}"))throw new IllegalArgumentException("Bad session token");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        byte[] enc=c.doFinal(token.getBytes(StandardCharsets.UTF_8));
        if(!prefs.edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
          .putString("cipher",Base64.encodeToString(enc,Base64.NO_WRAP)).commit())throw new IllegalStateException("Unable to save session");
    }
    synchronized String token(){
        try {
            String iv=prefs.getString("iv",null), enc=prefs.getString("cipher",null);if(iv==null||enc==null)return null;
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));
            String token=new String(c.doFinal(Base64.decode(enc,Base64.NO_WRAP)),StandardCharsets.UTF_8);
            return token.matches("[a-fA-F0-9]{64}")?token:null;
        }catch(Exception e){return null;}
    }
    synchronized void clear(){prefs.edit().remove("iv").remove("cipher").commit();}
}
