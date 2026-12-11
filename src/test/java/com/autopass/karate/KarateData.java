package com.autopass.karate;

import java.util.Random;
import java.util.UUID;

/**
 * Unique, valid test data for the Karate scenarios (called from the feature files).
 * Values are random so the suite can also run repeatedly against a database that keeps old data.
 */
public final class KarateData {

    private static final Random RANDOM = new Random();

    private KarateData() {
    }

    public static String email() {
        return "karate-" + UUID.randomUUID() + "@example.com";
    }

    /** Valid CPF: 9 random digits plus the two check digits. */
    public static String cpf() {
        String base = digits(9);
        int first = cpfDigit(base, 10);
        int second = cpfDigit(base + first, 11);
        return base + first + second;
    }

    /** Valid CNPJ: 8 random digits + branch 0001 + the two check digits. */
    public static String cnpj() {
        String base = digits(8) + "0001";
        int first = cnpjDigit(base, new int[]{5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
        int second = cnpjDigit(base + first, new int[]{6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
        return base + first + second;
    }

    /** Mercosul-style plate, e.g. ABC1D23. */
    public static String plate() {
        return "" + letter() + letter() + letter() + RANDOM.nextInt(10) + letter() + RANDOM.nextInt(10)
                + RANDOM.nextInt(10);
    }

    public static String tagCode() {
        return "TAG-" + UUID.randomUUID().toString().substring(0, 13).toUpperCase();
    }

    private static char letter() {
        return (char) ('A' + RANDOM.nextInt(26));
    }

    private static String digits(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }

    private static int cpfDigit(String digits, int weightStart) {
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            sum += (digits.charAt(i) - '0') * (weightStart - i);
        }
        int rest = (sum * 10) % 11;
        return rest == 10 ? 0 : rest;
    }

    private static int cnpjDigit(String digits, int[] weights) {
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            sum += (digits.charAt(i) - '0') * weights[i];
        }
        int rest = sum % 11;
        return rest < 2 ? 0 : 11 - rest;
    }
}
