package com.course_aura_hub.file.scan;

/** The scanner gave no verdict; the upload is refused, or accepted unscanned when fail-open is on. */
public class ScannerUnavailableException extends RuntimeException {

    public ScannerUnavailableException(String message) {
        super(message);
    }

    public ScannerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
