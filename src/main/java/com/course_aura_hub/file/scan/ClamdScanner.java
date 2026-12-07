package com.course_aura_hub.file.scan;

import com.course_aura_hub.common.resilience.CircuitBreaker;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Scans with a ClamAV daemon over its INSTREAM command: the file goes in length-prefixed chunks and clamd answers
 * "stream: OK" or "stream: {signature} FOUND". Plain JDK sockets, no client library. Runs through the
 * "virus-scanner" circuit breaker, so a dead clamd fails fast instead of holding every upload for the timeout.
 */
public class ClamdScanner implements MalwareScanner {

    private static final byte[] INSTREAM = "zINSTREAM\0".getBytes(StandardCharsets.US_ASCII);
    private static final int CHUNK = 64 * 1024;
    private static final int MAX_REPLY = 1024;
    private static final String PREFIX = "stream: ";
    private static final String FOUND = " FOUND";

    private final FileScanProperties properties;
    private final CircuitBreaker breaker;

    public ClamdScanner(FileScanProperties properties, CircuitBreaker breaker) {
        this.properties = properties;
        this.breaker = breaker;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Result scan(InputStream content) {
        if (!breaker.tryAcquire()) {
            throw new ScannerUnavailableException("The virus scanner kept failing; paused for now");
        }
        try {
            Result result = send(content);
            breaker.recordSuccess();
            return result;
        } catch (ScannerUnavailableException ex) {
            breaker.recordFailure();
            throw ex;
        } catch (RuntimeException ex) {
            breaker.recordSuccess();
            throw ex;
        }
    }

    private Result send(InputStream content) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(properties.host(), properties.port()),
                    (int) properties.connectTimeout().toMillis());
            socket.setSoTimeout((int) properties.readTimeout().toMillis());
            OutputStream out = new BufferedOutputStream(socket.getOutputStream(), CHUNK + 4);
            out.write(INSTREAM);
            byte[] buffer = new byte[CHUNK];
            int read;
            while ((read = content.read(buffer)) > 0) {
                out.write(ByteBuffer.allocate(4).putInt(read).array());
                out.write(buffer, 0, read);
            }
            // A zero-length chunk ends the stream
            out.write(new byte[4]);
            out.flush();
            return verdict(readReply(socket.getInputStream()));
        } catch (IOException ex) {
            throw new ScannerUnavailableException("The virus scanner is unreachable (" + ex.getClass().getSimpleName() + ")", ex);
        }
    }

    /** "stream: OK", "stream: Eicar-Test-Signature FOUND", or an error such as a size limit. */
    static Result verdict(String reply) {
        if (reply.equals(PREFIX + "OK")) {
            return Result.clean();
        }
        if (reply.startsWith(PREFIX) && reply.endsWith(FOUND)) {
            return Result.infected(reply.substring(PREFIX.length(), reply.length() - FOUND.length()));
        }
        throw new ScannerUnavailableException("The virus scanner gave no verdict: " + reply);
    }

    /** The answer, up to clamd's terminating NUL (or the end of the connection). */
    private static String readReply(InputStream in) throws IOException {
        ByteArrayOutputStream reply = new ByteArrayOutputStream();
        int next;
        while ((next = in.read()) > 0 && reply.size() < MAX_REPLY) {
            reply.write(next);
        }
        return reply.toString(StandardCharsets.US_ASCII).trim();
    }
}
