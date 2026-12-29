package com.caustic.launcher;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Bearer licenses. The issuer's private key never belongs in an APK. */
public final class License {
    public static final String PREFIX="CAUSTIC1.";
    public static byte[] payload(String id) {
        return ("com.caustic.launcher/pro/lifetime/v1/"+id).getBytes(StandardCharsets.US_ASCII);
    }

    public static boolean valid(String publicKey,String token) {
        if(token==null || publicKey==null || publicKey.isEmpty() || token.length()>220) return false;
        try {
            String[] fields=token.split("\\.",-1);
            if(fields.length!=3 || !token.startsWith(PREFIX) ||
                 !fields[1].matches("[0-9a-f]{32}") || !fields[2].matches("[A-Za-z0-9_-]{80,110}")) return false;
            byte[] sig=Base64.getUrlDecoder().decode(fields[2]);
            if(!Base64.getUrlEncoder().withoutPadding().encodeToString(sig).equals(fields[2])) return false;
            PublicKey key=KeyFactory.getInstance("EC").generatePublic(
                    new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)));
            Signature verifier=Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(key);
            verifier.update(payload(fields[1]));
            return verifier.verify(sig);
        } catch(GeneralSecurityException | IllegalArgumentException error) { return false; }
    }
}
