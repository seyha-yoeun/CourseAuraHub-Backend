package com.course_aura_hub.file.scan;

import com.course_aura_hub.common.resilience.CircuitBreaker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The INSTREAM conversation with clamd, against a fake clamd on a local port. A made-up marker stands in for a
 * virus: the real EICAR test string would make antivirus on a developer's machine quarantine this file.
 */
class ClamdScannerTest {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private ServerSocket server;
    private volatile String command;
    private volatile byte[] received;

    @AfterEach
    void stop() throws IOException {
        executor.shutdownNow();
        if (server != null) {
            server.close();
        }
    }

    @Test
    void aCleanFile_isClean_andArrivesWhole() throws Exception {
        int port = fakeClamd(body -> "stream: OK");

        MalwareScanner.Result result = scanner(port).scan(new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)));

        assertThat(result.infected()).isFalse();
        awaitReceived();
        assertThat(command).isEqualTo("zINSTREAM");
        assertThat(new String(received, StandardCharsets.UTF_8)).isEqualTo("hello");
    }

    @Test
    void aVirus_isReportedWithItsName() throws Exception {
        int port = fakeClamd(body -> new String(body, StandardCharsets.UTF_8).contains("PRETEND-VIRUS")
                ? "stream: Test.Pretend-Virus FOUND" : "stream: OK");

        MalwareScanner.Result result = scanner(port).scan(new ByteArrayInputStream("xx PRETEND-VIRUS xx".getBytes(StandardCharsets.UTF_8)));

        assertThat(result.infected()).isTrue();
        assertThat(result.signature()).isEqualTo("Test.Pretend-Virus");
    }

    @Test
    void aLargeFile_goesInChunks_andArrivesWhole() throws Exception {
        byte[] content = new byte[200 * 1024];
        new Random(7).nextBytes(content);
        int port = fakeClamd(body -> "stream: OK");

        scanner(port).scan(new ByteArrayInputStream(content));

        awaitReceived();
        assertThat(received).isEqualTo(content);
    }

    @Test
    void anErrorReply_isNoVerdict() throws Exception {
        int port = fakeClamd(body -> "INSTREAM size limit exceeded. ERROR");

        assertThatThrownBy(() -> scanner(port).scan(new ByteArrayInputStream(new byte[10])))
                .isInstanceOf(ScannerUnavailableException.class);
    }

    @Test
    void nothingListening_isUnavailable_andTheBreakerThenFailsFast() throws Exception {
        int port;
        try (ServerSocket closed = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = closed.getLocalPort();
        }
        ClamdScanner scanner = scanner(port);
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> scanner.scan(new ByteArrayInputStream(new byte[1])))
                    .isInstanceOf(ScannerUnavailableException.class)
                    .hasMessageContaining("unreachable");
        }
        assertThatThrownBy(() -> scanner.scan(new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(ScannerUnavailableException.class)
                .hasMessageContaining("paused");
    }

    @Test
    void replies_areReadAsVerdicts() {
        assertThat(ClamdScanner.verdict("stream: OK").infected()).isFalse();
        assertThat(ClamdScanner.verdict("stream: Win.Test.X FOUND").signature()).isEqualTo("Win.Test.X");
        assertThatThrownBy(() -> ClamdScanner.verdict("")).isInstanceOf(ScannerUnavailableException.class);
    }

    private ClamdScanner scanner(int port) {
        FileScanProperties properties = new FileScanProperties(true, "127.0.0.1", port, Duration.ofSeconds(2),
                Duration.ofSeconds(5), DataSize.ofMegabytes(25), false);
        return new ClamdScanner(properties, new CircuitBreaker("virus-scanner", 3, Duration.ofSeconds(30)));
    }

    /** One connection: reads the command and the chunks, then answers what {@code answer} says. */
    private int fakeClamd(Function<byte[], String> answer) throws IOException {
        server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        executor.submit(() -> {
            try (Socket socket = server.accept()) {
                DataInputStream in = new DataInputStream(socket.getInputStream());
                ByteArrayOutputStream name = new ByteArrayOutputStream();
                int next;
                while ((next = in.read()) > 0) {
                    name.write(next);
                }
                command = name.toString(StandardCharsets.US_ASCII);
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                int length;
                while ((length = in.readInt()) > 0) {
                    body.write(in.readNBytes(length));
                }
                received = body.toByteArray();
                socket.getOutputStream().write((answer.apply(received) + "\0").getBytes(StandardCharsets.US_ASCII));
                socket.getOutputStream().flush();
            }
            return null;
        });
        return server.getLocalPort();
    }

    private void awaitReceived() throws InterruptedException {
        for (int i = 0; i < 50 && received == null; i++) {
            Thread.sleep(20);
        }
    }
}
