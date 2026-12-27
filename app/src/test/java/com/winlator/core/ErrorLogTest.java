package com.winlator.core;

import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.*;

public class ErrorLogTest {
    @After public void tearDown() {
        ErrorLog.clear();
    }

    @Test public void keepsTheLastEntries() {
        for (int i = 0; i < 20; i++) ErrorLog.add("error "+i);
        String[] entries = ErrorLog.getEntries();
        assertEquals("error 19", entries[entries.length - 1]);
        assertEquals("error "+(20 - entries.length), entries[0]);
    }

    @Test public void repeatedErrorIsAddedOnce() {
        ErrorLog.add("a");
        for (int i = 0; i < 100; i++) ErrorLog.add("b");
        assertArrayEquals(new String[]{"a", "b"}, ErrorLog.getEntries());
    }
}
