package com.caustic.launcher;

import java.security.*;
import java.util.Base64;

public final class CoreChecks {
    static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
    static String issue(KeyPair pair,String id) throws Exception {
        Signature sig=Signature.getInstance("SHA256withECDSA");
        sig.initSign(pair.getPrivate());
        sig.update(License.payload(id));
        return License.PREFIX+id+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign());
    }
    public static void main(String[] args) throws Exception {
        KeyPairGenerator generator=KeyPairGenerator.getInstance("EC");
        generator.initialize(256);
        KeyPair pair=generator.generateKeyPair();
        String publicKey=Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        String id="1234567890abcdef1234567890abcdef";
        String token=issue(pair,id);
        check(License.valid(publicKey,token),"valid lifetime license");
        check(!License.valid(publicKey,token.replace(id,"0"+id.substring(1))),"changed order");
        check(!License.valid(publicKey,issue(generator.generateKeyPair(),id)),"wrong issuer");
        check(!License.valid(publicKey,token+"."),"trailing data");
        check(!License.valid(publicKey,""),"missing key");
        check(!License.valid("",token),"missing issuer");
        check(!License.valid(publicKey,token.substring(0,token.length()-10)),"truncated key");
        FrameBudget budget=new FrameBudget();
        for(int i=0;i<35;i++)check(!budget.sample(30,16),"isolated burst");
        check(budget.sample(30,16),"sustained slowness");
        for(int i=0;i<179;i++)check(budget.sample(5,16),"premature recovery");
        check(!budget.sample(5,16),"recovered");
        System.out.println("PASS: seven license checks and frame degradation / recovery");
    }
}
