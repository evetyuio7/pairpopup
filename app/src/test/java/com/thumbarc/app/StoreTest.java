package com.thumbarc.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class StoreTest {
 @Test public void sensitiveScreens(){assertTrue(Store.sensitive("com.android.settings"));assertTrue(Store.sensitive("com.google.android.apps.familylink"));assertTrue(Store.sensitive("PaymentActivity"));assertTrue(Store.sensitive("PermissionDialog"));assertFalse(Store.sensitive("com.instagram.android"));assertFalse(Store.sensitive("MainActivity"));}
 @Test public void scope(){Store.Target t=new Store.Target("id","Home","MainActivity",.5f,.5f,100,200,1);assertTrue(Store.matches(t,"MainActivity"));assertFalse(Store.matches(t,"DirectActivity"));t.appWide=true;assertTrue(Store.matches(t,"DirectActivity"));}
}
