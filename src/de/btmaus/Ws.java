package de.btmaus;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Kleiner WebSocket-Client. Das Zertifikat des Fernsehers ist selbst ausgestellt: Es wird beim ersten Mal gemerkt
 *  und muss danach gleich bleiben. */
final class Ws {
    private static final SecureRandom RND = new SecureRandom();
    private final Socket s;
    private final InputStream in;
    private final OutputStream out;
    /** Fingerabdruck des Zertifikats dieser Verbindung (leer ohne TLS). */
    String pin = "";

    Ws(String host, int port, boolean tls, String path, String wantPin) throws IOException {
        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress(host, port), 5000);
            raw.setSoTimeout(8000);
            raw.setTcpNoDelay(true);
            s = tls ? secure(raw, host, port, wantPin) : raw;
            in = new BufferedInputStream(s.getInputStream());
            out = s.getOutputStream();
            byte[] k = new byte[16];
            RND.nextBytes(k);
            String key = Base64.getEncoder().encodeToString(k);
            out.write(("GET " + path + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + key + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            StringBuilder h = new StringBuilder();
            while (h.indexOf("\r\n\r\n") < 0) {
                h.append((char) need());
                if (h.length() > 16384) throw new IOException("Antwort zu lang");
            }
            if (!h.toString().startsWith("HTTP/1.1 101")) throw new IOException("Abgelehnt: " + h.substring(0, Math.min(40, h.length())).trim());
            s.setSoTimeout(40000);
        } catch (IOException | RuntimeException e) {
            try { raw.close(); } catch (IOException x) { /* egal */ }
            throw e;
        }
    }

    private Socket secure(Socket raw, String host, int port, String wantPin) throws IOException {
        try {
            SSLContext c = SSLContext.getInstance("TLS");
            c.init(null, new TrustManager[]{new X509TrustManager() {
                @Override public void checkClientTrusted(X509Certificate[] a, String t) throws CertificateException { throw new CertificateException(); }
                @Override public void checkServerTrusted(X509Certificate[] a, String t) throws CertificateException {
                    try {
                        pin = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(a[0].getEncoded()));
                    } catch (Exception e) { throw new CertificateException(e); }
                    if (wantPin != null && !wantPin.isEmpty() && !wantPin.equals(pin)) throw new CertificateException("PIN");
                }
                @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            }}, RND);
            SSLSocket t = (SSLSocket) c.getSocketFactory().createSocket(raw, host, port, true);
            t.startHandshake();
            return t;
        } catch (java.security.GeneralSecurityException e) { throw new IOException(e); }
    }

    private int need() throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException("Verbindung beendet");
        return b;
    }

    void send(String text) throws IOException { frame(1, text.getBytes(StandardCharsets.UTF_8)); }
    void ping() throws IOException { frame(9, new byte[0]); }

    private synchronized void frame(int op, byte[] d) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(d.length + 14);
        b.write(0x80 | op);
        if (d.length < 126) b.write(0x80 | d.length);
        else if (d.length < 65536) { b.write(0x80 | 126); b.write(d.length >> 8); b.write(d.length); }
        else { b.write(0x80 | 127); for (int i = 7; i >= 0; i--) b.write((int) ((long) d.length >> (8 * i))); }
        byte[] m = new byte[4];
        RND.nextBytes(m);
        b.write(m, 0, 4);
        for (int i = 0; i < d.length; i++) b.write(d[i] ^ m[i & 3]);
        out.write(b.toByteArray());
        out.flush();
    }

    /** Nächste Textnachricht; null bei geordnetem Ende. */
    String read() throws IOException {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        while (true) {
            int a = need(), l = need();
            long n = l & 127;
            if (n == 126) n = need() << 8 | need();
            else if (n == 127) { n = 0; for (int i = 0; i < 8; i++) n = n << 8 | need(); }
            if (n < 0 || n + msg.size() > 1 << 20) throw new IOException("Nachricht zu groß");
            byte[] m = new byte[4];
            if ((l & 128) != 0) for (int i = 0; i < 4; i++) m[i] = (byte) need();
            byte[] d = new byte[(int) n];
            for (int i = 0; i < d.length; i++) d[i] = (byte) (need() ^ m[i & 3]);
            int op = a & 15;
            if (op == 8) return null;
            if (op == 9) { frame(10, d); continue; }
            if (op == 10) { if (lazy) { s.setSoTimeout(40000); lazy = false; } continue; }
            msg.write(d, 0, d.length);
            if ((a & 128) != 0) return new String(msg.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private boolean lazy;
    /** Zeitgrenze erst, wenn die Gegenseite gezeigt hat, dass sie auf Pings antwortet. */
    void lazyTimeout() throws IOException { lazy = true; s.setSoTimeout(0); }

    void close() { try { s.close(); } catch (IOException e) { /* egal */ } }
}
