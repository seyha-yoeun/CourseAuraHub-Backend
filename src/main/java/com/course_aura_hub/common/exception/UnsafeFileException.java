package com.course_aura_hub.common.exception;

/** An uploaded file the virus check found infected (422): it was deleted, and the uploader should use another. */
public class UnsafeFileException extends RuntimeException {

    public UnsafeFileException(String message) {
        super(message);
    }
}
