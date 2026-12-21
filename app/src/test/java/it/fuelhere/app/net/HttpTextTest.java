package it.fuelhere.app.net;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class HttpTextTest {
    @Test public void cancelsDownloadWithoutContentLengthBeforeCompletion() throws Exception {
        byte[] body = new byte[256 * 1024];
        try (ServerSocket server = new ServerSocket(0)) {
            Thread response = new Thread(() -> {
                try (var socket = server.accept()) {
                    var request = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    for (String line; (line = request.readLine()) != null && !line.isEmpty();) { }
                    var output = socket.getOutputStream();
                    output.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    output.write(body);
                } catch (IOException expected) {
                    // The client may close the connection before the complete response is sent.
                }
            });
            response.setDaemon(true);
            response.start();
            ByteArrayOutputStream received = new ByteArrayOutputStream();
            AtomicInteger checks = new AtomicInteger();
            String url = "http://127.0.0.1:" + server.getLocalPort() + "/archive";
            assertThrows(CancellationException.class, () -> HttpText.download(url, 5000,
                    received, body.length, percent -> {}, () -> {
                        if (checks.incrementAndGet() == 4) throw new CancellationException();
                    }));
            assertTrue(received.size() > 0);
            assertTrue(received.size() < body.length);
            response.join(5000);
        }
    }
}
