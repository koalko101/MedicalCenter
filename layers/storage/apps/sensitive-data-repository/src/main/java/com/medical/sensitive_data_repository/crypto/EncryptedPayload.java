package com.medical.sensitive_data_repository.crypto;

public record EncryptedPayload(byte[] encapsulation, byte[] nonce, byte[] ciphertext) { }
