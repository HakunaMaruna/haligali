package com.haligali.messenger.util;

import org.junit.Test;
import static org.junit.Assert.*;

public class BackupFormatTest {
    @Test
    public void roundTrip() throws Exception {
        byte[] plain = "hello-backup".getBytes("UTF-8");
        byte[] enc = BackupFormat.encrypt(plain, "pass12345".toCharArray());
        byte[] dec = BackupFormat.decrypt(enc, "pass12345".toCharArray());
        assertArrayEquals(plain, dec);
        assertFalse(new String(enc, "ISO-8859-1").contains("hello-backup"));
    }

    @Test(expected = BackupFormat.InvalidBackupException.class)
    public void wrongPasswordFails() throws Exception {
        byte[] enc = BackupFormat.encrypt("secret".getBytes("UTF-8"), "pass12345".toCharArray());
        BackupFormat.decrypt(enc, "wrongpass".toCharArray());
    }
}
