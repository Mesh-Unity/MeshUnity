// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.util.ArrayList;
import java.util.List;

/** Systematic Vandermonde code over GF(256), as used by Voicetastic. */
final class ReedSolomon {
    private static final int[] EXP = new int[510];
    private static final int[] LOG = new int[256];

    static {
        int value = 1;
        for (int i = 0; i < 255; i++) {
            EXP[i] = value;
            LOG[value] = i;
            value <<= 1;
            if ((value & 256) != 0) value ^= 0x11d;
        }
        for (int i = 255; i < EXP.length; i++) EXP[i] = EXP[i - 255];
    }

    static byte[] parity(byte[][] data, int index, int size) {
        int[] weights = coefficients(data.length, data.length + index);
        byte[] result = new byte[size];
        for (int i = 0; i < data.length; i++) combine(result, data[i], weights[i]);
        return result;
    }

    static int recover(byte[][] data, byte[][] parity, int size) {
        List<Integer> holes = new ArrayList<>();
        for (int i = 0; i < data.length; i++) if (data[i] == null) holes.add(i);
        int count = holes.size();
        if (count == 0 || count > 16) return 0;
        int[][] matrix = new int[count][count];
        byte[][] shards = new byte[count][];
        int row = 0;
        for (int i = 0; i < parity.length && row < count; i++) {
            if (parity[i] == null || data.length + i > 255) continue;
            int[] weights = coefficients(data.length, data.length + i);
            for (int j = 0; j < count; j++) matrix[row][j] = weights[holes.get(j)];
            byte[] body = parity[i].clone();
            for (int j = 0; j < data.length; j++) if (data[j] != null) combine(body, data[j], weights[j]);
            shards[row++] = body;
        }
        if (row < count) return 0;
        for (int col = 0; col < count; col++) {
            int pivot = col;
            while (pivot < count && matrix[pivot][col] == 0) pivot++;
            if (pivot == count) return 0;
            if (pivot != col) {
                int[] old = matrix[col]; matrix[col] = matrix[pivot]; matrix[pivot] = old;
                byte[] previous = shards[col]; shards[col] = shards[pivot]; shards[pivot] = previous;
            }
            int inverse = EXP[255 - LOG[matrix[col][col]]];
            for (int j = col; j < count; j++) matrix[col][j] = multiply(matrix[col][j], inverse);
            for (int j = 0; j < size; j++) shards[col][j] = (byte) multiply(Wire.u(shards[col][j]), inverse);
            for (int r = 0; r < count; r++) {
                int factor = matrix[r][col];
                if (r == col || factor == 0) continue;
                for (int j = col; j < count; j++) matrix[r][j] ^= multiply(matrix[col][j], factor);
                combine(shards[r], shards[col], factor);
            }
        }
        for (int i = 0; i < count; i++) data[holes.get(i)] = shards[i];
        return count;
    }

    private static int[] coefficients(int dataCount, int point) {
        int[] row = new int[dataCount];
        for (int i = 0; i < dataCount; i++) {
            int numerator = 1, denominator = 1;
            for (int j = 0; j < dataCount; j++) {
                if (i == j) continue;
                numerator = multiply(numerator, point ^ j);
                denominator = multiply(denominator, i ^ j);
            }
            row[i] = multiply(numerator, EXP[255 - LOG[denominator]]);
        }
        return row;
    }

    private static void combine(byte[] output, byte[] shard, int coefficient) {
        for (int i = 0; i < shard.length; i++) output[i] ^= (byte) multiply(Wire.u(shard[i]), coefficient);
    }

    private static int multiply(int a, int b) { return a == 0 || b == 0 ? 0 : EXP[LOG[a] + LOG[b]]; }

    private ReedSolomon() { }
}
