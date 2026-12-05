package com.thumbarc.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class StoreTest {
 @Test public void sensitiveScreens(){assertTrue(Store.sensitive("com.android.settings"));assertTrue(Store.sensitive("com.google.android.apps.familylink"));assertTrue(Store.sensitive("PaymentActivity"));assertTrue(Store.sensitive("PermissionDialog"));assertFalse(Store.sensitive("com.instagram.android"));assertFalse(Store.sensitive("MainActivity"));}
}
