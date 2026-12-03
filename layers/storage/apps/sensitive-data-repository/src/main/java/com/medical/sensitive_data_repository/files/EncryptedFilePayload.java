package com.medical.sensitive_data_repository.files;

public record EncryptedFilePayload(byte[] ciphertext, byte[] encapsulation, byte[] nonce) { }
