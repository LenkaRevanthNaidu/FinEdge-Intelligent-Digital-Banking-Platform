package com.finedge.payment.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** HMAC-SHA256: only someone who knows the secret can make the signature that belongs to a message. */
final class RazorpaySignature {

    private RazorpaySignature() {
    }

    static boolean matches(byte[] message, String secret, String signature) {
        // isEqual takes the same time wherever the first difference is, so timing gives no hints.
        return signature != null && MessageDigest.isEqual(
                sign(message, secret).getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
    }

    static String sign(byte[] message, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Every Java version has HmacSHA256", ex);
        }
    }
}
