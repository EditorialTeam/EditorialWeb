package com.editorial.user.exception;

public class FileNotUploadedException extends RuntimeException {
    public FileNotUploadedException(String message) {
        super(message);
    }
    public FileNotUploadedException() {super();}
}
