// SPDX-License-Identifier: GPL-3.0-or-later
package net.pgaskin.remotedesktop;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import org.json.JSONObject;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;

final class AppUpdate {
    private static final String[] SOURCES = {
        "https://gh.yc.dotx.online/",
        "https://v6.gh-proxy.com/",
        "https://gh-proxy.com/",
        "https://edgeone.gh-proxy.com/",
        "https://ghproxy.net/",
        ""
    };
    private static final String RELEASES = "https://github.com/jjundot/vento/releases/";
    final String tag;
    final long code;

    final String versionName;

    AppUpdate(String tag, long code) throws IOException {
        if (code != codeForTag(tag)) throw new IOException("Version code does not match tag");
        this.tag = tag;
        this.code = code;
        this.versionName = tag.substring(1).split("-", 2)[0];
    }

    static long codeForTag(String tag) throws IOException {
        if (!tag.matches("v[1-9][0-9]{0,5}(-b[1-9][0-9]{0,3})?"))
            throw new IOException("Invalid release tag");
        String[] parts = tag.substring(1).split("-b", 2);
        long version = Long.parseLong(parts[0]);
        long code = version <= 11 && parts.length == 1 ? version
                : version * 10000 + (parts.length == 2 ? Long.parseLong(parts[1]) : 0);
        if (code > 2100000000L) throw new IOException("Version code exceeds Android limit");
        return code;
    }

    interface Progress { void show(String text); }
    interface Attempt<T> { T run(String prefix, String source) throws Exception; }

    static <T> T firstAvailable(Attempt<T> action) throws Exception {
        Exception last = null;
        for (int i = 0; i < SOURCES.length; i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            try {
                return action.run(SOURCES[i], SOURCES[i].isEmpty() ? "GitHub" : URI.create(SOURCES[i]).getHost());
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                last = e;
            }
        }
        throw new IOException("所有线路均失败，请稍后重试", last);
    }

    private static void copy(String url, OutputStream out, int limit, Progress progress)
            throws Exception {
        HttpsURLConnection c = (HttpsURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setConnectTimeout(6000);
            c.setReadTimeout(progress == null ? 6000 : 15000);
            c.setUseCaches(false);
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setRequestProperty("User-Agent", "Vento");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (c.getResponseCode() != 200 || !"https".equals(c.getURL().getProtocol()))
                throw new IOException("下载失败");
            long size = c.getContentLengthLong();
            if (size > limit) throw new IOException("文件过大");
            long start = System.nanoTime();
            int total = 0, next = 0;
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[32768];
                for (int n; (n = in.read(buf)) != -1;) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    if (System.nanoTime() - start > (progress == null ? 10L : 300L) * 1000000000L)
                        throw new IOException("下载超时");
                    total += n;
                    if (total > limit) throw new IOException("文件过大");
                    out.write(buf, 0, n);
                    if (progress != null && total >= next) {
                        progress.show(size > 0 ? total * 100L / size + "%" : total / 1024 + " KB");
                        next = total + 262144;
                    }
                }
            }
            if (size >= 0 && total != size) throw new IOException("文件不完整");
        } finally {
            c.disconnect();
        }
    }

    static AppUpdate latest() throws Exception {
        try {
            return firstAvailable((prefix, source) -> {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                long ts = System.currentTimeMillis() / 1000L;
                copy(prefix + RELEASES + "latest/download/android-update.json?t=" + ts, out, 16384, null);
                JSONObject json = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
                return new AppUpdate(json.getString("tag"), json.getLong("versionCode"));
            });
        } catch (IOException missingManifest) {
            // Releases through v10 did not include a manifest.
        }
        return firstAvailable((prefix, source) -> {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(prefix + "https://api.github.com/repos/jjundot/vento/releases/latest",
                    out, 512 << 10, null);
            JSONObject release = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
            String tag = release.getString("tag_name");
            if (release.getBoolean("draft") || release.getBoolean("prerelease"))
                throw new IOException("Unpublished release");
            org.json.JSONArray assets = release.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                if ("Vento.apk".equals(assets.getJSONObject(i).getString("name")))
                    return new AppUpdate(tag, codeForTag(tag));
            }
            throw new IOException("Missing Vento.apk");
        });
    }

    File download(Context context, Progress progress) throws Exception {
        String name = "Vento.apk";
        File dir = new File(context.getCacheDir(), "updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建下载目录");
        File[] old = dir.listFiles();
        if (old != null) {
            for (File item : old) {
                if (item.lastModified() < System.currentTimeMillis() - 86400000L)
                    item.delete();
            }
        }
        return firstAvailable((prefix, source) -> {
            progress.show(source);
            File file = File.createTempFile("update-", ".apk", dir);
            try {
                try (OutputStream out = new FileOutputStream(file)) {
                    copy(prefix + RELEASES + "download/" + tag + "/" + name + "?b=" + code, out, 128 << 20,
                            amount -> progress.show(source + " · " + amount));
                }
                progress.show(context.getString(R.string.update_verify));
                verify(context, file);
                return file;
            } catch (Exception e) {
                file.delete();
                throw e;
            }
        });
    }

    private void verify(Context context, File file) throws Exception {
        PackageManager pm = context.getPackageManager();
        PackageInfo current = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo apk = pm.getPackageArchiveInfo(file.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (apk == null || !current.packageName.equals(apk.packageName)
                || current.signingInfo == null || apk.signingInfo == null
                || !Arrays.equals(current.signingInfo.getApkContentsSigners(),
                        apk.signingInfo.getApkContentsSigners())
                || apk.getLongVersionCode() != code
                || code <= current.getLongVersionCode()
                || !versionName.equals(apk.versionName))
            throw new IOException("安装包身份或版本不匹配");
    }
}
