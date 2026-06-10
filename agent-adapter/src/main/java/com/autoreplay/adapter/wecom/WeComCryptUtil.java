package com.autoreplay.adapter.wecom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;

/**
 * 企业微信消息加解密工具。
 * 实现 AES-256-CBC 加解密 + PKCS#7 padding。
 */
public class WeComCryptUtil {

    private static final Logger log = LoggerFactory.getLogger(WeComCryptUtil.class);

    private final byte[] aesKey;

    public WeComCryptUtil(String encodingAesKey) {
        // encodingAesKey 是 Base64 编码的 43 字符字符串，补 "=" 后解码得到 32 字节的 AES Key
        this.aesKey = Base64.getDecoder().decode(encodingAesKey + "=");
    }

    /**
     * 生成企业微信签名: SHA1(sort(token, timestamp, nonce, encrypt))
     */
    public static String generateSignature(String token, String timestamp,
                                            String nonce, String encrypt) {
        try {
            String[] arr = {token, timestamp, nonce, encrypt};
            Arrays.sort(arr);
            String raw = String.join("", arr);
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            return bytesToHex(digest);
        } catch (NoSuchAlgorithmException e) {
            log.error("SHA-1 not available", e);
            return "";
        }
    }

    /**
     * 验证企业微信签名: SHA1(sort(token, timestamp, nonce, encrypt))
     */
    public static boolean verifySignature(String token, String timestamp,
                                           String nonce, String encrypt,
                                           String msgSignature) {
        try {
            String[] arr = {token, timestamp, nonce, encrypt};
            Arrays.sort(arr);
            String raw = String.join("", arr);
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            String expected = bytesToHex(digest);
            return expected.equalsIgnoreCase(msgSignature);
        } catch (NoSuchAlgorithmException e) {
            log.error("SHA-1 not available", e);
            return false;
        }
    }

    /**
     * 解密企业微信消息体。
     * 密文格式: 16字节随机字符串 + 4字节消息长度 + 明文 + CorpID
     */
    public String decrypt(String encryptedMsg) {
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            SecretKeySpec keySpec = new SecretKeySpec(aesKey, "AES");
            IvParameterSpec iv = new IvParameterSpec(aesKey, 0, 16);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, iv);

            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(encryptedMsg));

            // 去除 PKCS#7 padding
            int pad = decrypted[decrypted.length - 1] & 0xFF;
            int contentLen = decrypted.length - pad;

            // 跳过 16 字节随机字符串 + 4 字节消息长度 → 明文
            byte[] content = Arrays.copyOfRange(decrypted, 20, contentLen);
            return new String(content, StandardCharsets.UTF_8);

        } catch (Exception e) {
            log.error("Failed to decrypt WeCom message", e);
            throw new RuntimeException("Decrypt error", e);
        }
    }

    /**
     * 加密回复消息。
     */
    public String encrypt(String plainText) {
        try {
            // 16 字节随机字符串 + 4 字节网络序长度 + 明文 + CorpID
            byte[] random = new byte[16];
            for (int i = 0; i < 16; i++) random[i] = (byte) (Math.random() * 256);

            byte[] textBytes = plainText.getBytes(StandardCharsets.UTF_8);
            byte[] lenBytes = intToNetworkBytes(textBytes.length);

            byte[] plain = new byte[random.length + lenBytes.length + textBytes.length];
            System.arraycopy(random, 0, plain, 0, 16);
            System.arraycopy(lenBytes, 0, plain, 16, 4);
            System.arraycopy(textBytes, 0, plain, 20, textBytes.length);

            // PKCS#7 padding
            int blockSize = 32;
            int padLen = blockSize - (plain.length % blockSize);
            byte[] padded = new byte[plain.length + padLen];
            System.arraycopy(plain, 0, padded, 0, plain.length);
            for (int i = plain.length; i < padded.length; i++) {
                padded[i] = (byte) padLen;
            }

            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            SecretKeySpec keySpec = new SecretKeySpec(aesKey, "AES");
            IvParameterSpec iv = new IvParameterSpec(aesKey, 0, 16);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, iv);

            return Base64.getEncoder().encodeToString(cipher.doFinal(padded));

        } catch (Exception e) {
            log.error("Failed to encrypt WeCom message", e);
            throw new RuntimeException("Encrypt error", e);
        }
    }

    private static byte[] intToNetworkBytes(int value) {
        return new byte[]{
                (byte) ((value >> 24) & 0xFF),
                (byte) ((value >> 16) & 0xFF),
                (byte) ((value >> 8) & 0xFF),
                (byte) (value & 0xFF)
        };
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
