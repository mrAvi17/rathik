package in.rathik.nativeapp;
import java.util.Arrays;
public final class ProofTest {
 public static void main(String[] args)throws Exception{
   char[] p="test-only-pass-123".toCharArray();
   String proof=AuthProof.derive("EXAMPLE_TEST",p);
   if(!proof.equals("125843685e1ad88dd2acd4bb1832f1420f252599632c62aca9c2fe694323f15a"))throw new AssertionError("Proof does not match server test vector");
   for(char c:p)if(c!=0)throw new AssertionError("Password not cleared");
   System.out.println("PBKDF2 server-compatible proof vector passed; password array cleared.");
 }
}
