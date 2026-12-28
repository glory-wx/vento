// SPDX-License-Identifier: GPL-3.0-or-later
package net.pgaskin.remotedesktop;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public final class AppUpdateTest {
    @Test public void requiresCanonicalTagMatchingCode() throws Exception {
        assertEquals(10L, new AppUpdate("v10", 10).code);
        for (String tag : new String[]{"v9", "v010", "v10/../", "10", "v10-beta"}) {
            assertThrows(IOException.class, () -> new AppUpdate(tag, 10));
        }
        assertThrows(IOException.class, () -> new AppUpdate("v0", 0));
        assertThrows(IOException.class, () -> new AppUpdate("v2147483648", 2147483648L));
    }

    @Test public void retriesMirrorsBeforeDirectDownload() throws Exception {
        List<String> tried = new ArrayList<>();
        String result = AppUpdate.firstAvailable((prefix, source) -> {
            tried.add(prefix);
            if (!prefix.isEmpty()) throw new IOException();
            return source;
        });
        assertEquals("GitHub", result);
        assertEquals(List.of(
                "https://gh.yc.dotx.online/",
                "https://v6.gh-proxy.com/",
                "https://gh-proxy.com/",
                "https://edgeone.gh-proxy.com/",
                "https://ghproxy.net/",
                ""), tried);
    }

    @Test public void cancellationStopsRetries() {
        List<String> tried = new ArrayList<>();
        assertThrows(InterruptedException.class, () -> AppUpdate.firstAvailable((prefix, source) -> {
            tried.add(prefix);
            throw new InterruptedException();
        }));
        assertEquals(1, tried.size());
    }
}
