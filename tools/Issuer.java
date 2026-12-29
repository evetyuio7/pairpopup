import com.caustic.launcher.License;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Run on the seller's machine only. Uses a PKCS#12 store made with keytool. */
public final class Issuer {
    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !(args[0].equals("public") || args[0].equals("issue")))
            throw new IllegalArgumentException("Usage: Issuer public|issue /private/path/issuer.p12");
        KeyStore store=KeyStore.getInstance("PKCS12");
        String secret=System.getenv("CAUSTIC_ISSUER_PASSWORD");
        if(secret==null && System.console()==null) throw new IllegalStateException("Use an interactive terminal");
        char[] pass=secret==null ? System.console().readPassword("Issuer password: "):secret.toCharArray();
        try {
            try(var input=Files.newInputStream(Path.of(args[1]))) { store.load(input,pass); }
            String pub=Base64.getEncoder().encodeToString(store.getCertificate("issuer").getPublicKey().getEncoded());
            if(args[0].equals("public")) { System.out.println(pub); return; }
            Signature signature=Signature.getInstance("SHA256withECDSA");
            signature.initSign((PrivateKey)store.getKey("issuer",pass));
            String id=UUID.randomUUID().toString().replace("-","");
            signature.update(License.payload(id));
            String token=License.PREFIX+id+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(signature.sign());
            if(!License.valid(pub,token)) throw new IllegalStateException("License validation failed");
            System.out.println(token);
        } finally { Arrays.fill(pass,'\0'); }
    }
}
