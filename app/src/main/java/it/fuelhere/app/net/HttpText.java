package it.fuelhere.app.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Blocking HTTP GET helpers; call them from {@link Background#IO}, never the main thread. */
public final class HttpText {
    private static final int DEFAULT_TIMEOUT_MS = 10000;

    /** Reads a response body as it arrives. */
    public interface BodyParser<T> {
        T parse(InputStream body) throws Exception;
    }

    private HttpText() {}

    public static String read(String address) throws IOException {
        return read(address, DEFAULT_TIMEOUT_MS);
    }

    /** Fetches {@code address} as UTF-8 text, sending each name/value pair in {@code headers}. */
    public static String read(String address, int timeoutMs, String... headers) throws IOException {
        return new String(bytes(address, timeoutMs, headers), StandardCharsets.UTF_8);
    }

    /** Fetches {@code address}; an HTTP error status throws, as {@link HttpURLConnection#getInputStream} does. */
    public static byte[] bytes(String address, int timeoutMs, String... headers) throws IOException {
        HttpURLConnection connection = open(address, timeoutMs, headers);
        try (InputStream stream = connection.getInputStream()) {
            return drain(stream);
        } finally {
            connection.disconnect();
        }
    }

    /** Like {@link #bytes}, but returns null for any status other than 200 OK. */
    public static byte[] bytesIfOk(String address, int timeoutMs, String... headers) throws IOException {
        HttpURLConnection connection = open(address, timeoutMs, headers);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return null;
            try (InputStream stream = connection.getInputStream()) {
                return drain(stream);
            }
        } finally {
            connection.disconnect();
        }
    }

    /** Passes the response body to {@code parser} without buffering it first. */
    public static <T> T stream(String address, int timeoutMs, BodyParser<T> parser) throws Exception {
        HttpURLConnection connection = open(address, timeoutMs);
        try (InputStream stream = connection.getInputStream()) {
            return parser.parse(stream);
        } finally {
            connection.disconnect();
        }
    }

    /** Streams a bounded download and reports whole percentages when the size is known. */
    public static void download(String address, int timeoutMs, java.io.OutputStream output, long limit,
                                java.util.function.IntConsumer progress) throws IOException {
        download(address, timeoutMs, output, limit, progress, () -> {});
    }

    public static void download(String address, int timeoutMs, java.io.OutputStream output, long limit,
                                java.util.function.IntConsumer progress, Runnable check) throws IOException {
        check.run();
        HttpURLConnection connection = open(address, timeoutMs);
        try (InputStream input = connection.getInputStream()) {
            check.run();
            long length = connection.getContentLengthLong();
            progress.accept(length > 0 ? 0 : -1);
            byte[] buffer = new byte[65536];
            long total = 0;
            int previous = 0;
            for (int n; (n = input.read(buffer)) != -1;) {
                check.run();
                total += n;
                if (total > limit) throw new IOException("Download exceeds size limit");
                output.write(buffer, 0, n);
                if (length > 0) {
                    int percent = (int) Math.min(100, total * 100 / length);
                    if (percent != previous) progress.accept(percent);
                    previous = percent;
                }
            }
            check.run();
            if (length >= 0 && total != length) throw new IOException("Incomplete download");
            if (previous != 100) progress.accept(100);
        } finally {
            connection.disconnect();
        }
    }

    /** The validators a server sent with a file, to ask it later whether the file has changed. */
    public record Validators(String etag, String lastModified) {
        public static final Validators NONE = new Validators(null, null);
    }

    /** Reads a changed response body, given the validators that came with it. */
    public interface ChangedParser<T> {
        T parse(InputStream body, Validators validators) throws Exception;
    }

    /**
     * Passes the body of {@code address} to {@code parser} unless it is unchanged since {@code known}:
     * then the server answers 304 Not Modified and this returns null.
     */
    public static <T> T streamIfChanged(String address, int timeoutMs, Validators known, ChangedParser<T> parser,
                                        String... headers) throws Exception {
        List<String> request = new ArrayList<>(Arrays.asList(headers));
        if (known.etag() != null) Collections.addAll(request, "If-None-Match", known.etag());
        if (known.lastModified() != null) Collections.addAll(request, "If-Modified-Since", known.lastModified());
        HttpURLConnection connection = open(address, timeoutMs, request.toArray(new String[0]));
        try {
            if (connection.getResponseCode() == HttpURLConnection.HTTP_NOT_MODIFIED) return null;
            Validators validators = new Validators(connection.getHeaderField("ETag"),
                    connection.getHeaderField("Last-Modified"));
            try (InputStream stream = connection.getInputStream()) {
                return parser.parse(stream, validators);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String address, int timeoutMs, String... headers) throws IOException {
        if (headers.length % 2 != 0) throw new IllegalArgumentException("Headers must be name/value pairs");
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(timeoutMs);
        connection.setReadTimeout(timeoutMs);
        for (int i = 0; i < headers.length; i += 2) connection.setRequestProperty(headers[i], headers[i + 1]);
        return connection;
    }

    private static byte[] drain(InputStream stream) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
        return bytes.toByteArray();
    }
}
