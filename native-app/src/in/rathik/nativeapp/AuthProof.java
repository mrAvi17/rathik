package in.rathik.nativeapp;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** A TLS-only password-equivalent prehash; never logged or persisted on device. */
final class AuthProof {
    static String derive(String username,char[] password)throws Exception{
        PBEKeySpec spec=null;byte[] plain=null;
        try{
            String n=username.toLowerCase(Locale.ROOT);
            spec=new PBEKeySpec(password,("rathik/native/password/v1/"+n).getBytes(StandardCharsets.UTF_8),600000,256);
            plain=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            StringBuilder out=new StringBuilder(64);
            for(byte b:plain){int v=b&255;out.append(Character.forDigit(v>>>4,16)).append(Character.forDigit(v&15,16));}
            return out.toString();
        }finally{if(spec!=null)spec.clearPassword();Arrays.fill(password,'\0');if(plain!=null)Arrays.fill(plain,(byte)0);}
    }
    private AuthProof(){}
}
