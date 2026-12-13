// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.nio.charset.StandardCharsets;

/** The project's Pix key and its static BR Code ("Pix copia e cola"), with no fixed amount. */
final class Pix {
    static final String KEY = "1e12f9e1-2c4e-4159-be29-d1bbf3fe6166";

    /** Bank apps the "pay in my bank" list offers when they are installed (package, name shown). */
    static final String[][] BANKS = {
            {"com.nu.production", "Nubank"}, {"com.itau", "Itaú"}, {"br.com.bb.android", "Banco do Brasil"}, // chave interna
            {"br.com.gabba.Caixa", "Caixa"}, {"br.gov.caixa.tem", "Caixa Tem"}, {"com.bradesco", "Bradesco"}, // chave interna
            {"br.com.bradesco.next", "Next"}, {"com.santander.app", "Santander"}, {"br.com.intermedium", "Inter"}, // chave interna
            {"com.c6bank.app", "C6 Bank"}, {"com.picpay", "PicPay"}, {"com.mercadopago.wallet", "Mercado Pago"}, // chave interna
            {"br.com.uol.ps.myaccount", "PagBank"}, {"br.com.neon", "Neon"}, {"br.com.sicoobnet", "Sicoob"}, // chave interna
            {"com.sicredi.app", "Sicredi"}, {"com.btg.pactual.digital", "BTG Pactual"}, {"br.com.original.bank", "Original"}, // chave interna
            {"com.xp.carteira", "XP"}, {"br.com.banrisul", "Banrisul"}, {"com.will.bank", "Will Bank"}, // chave interna
    };

    private Pix() {}

    /** EMV BR Code for {@link #KEY}: merchant "MESH UNITY", city "BRASIL", transaction id "***". */
    static String copyAndPaste() {
        String account = field("00", "br.gov.bcb.pix") + field("01", KEY);
        String body = field("00", "01") + field("26", account) + field("52", "0000") + field("53", "986")
                + field("58", "BR") + field("59", "MESH UNITY") + field("60", "BRASIL") + field("62", field("05", "***")) + "6304";
        return body + String.format("%04X", crc16(body));
    }

    private static String field(String id, String value) { return id + String.format("%02d", value.length()) + value; }

    /** CRC-16/CCITT-FALSE, as the BR Code specification asks. */
    static int crc16(String text) {
        int crc = 0xFFFF;
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) crc = (crc & 0x8000) != 0 ? ((crc << 1) ^ 0x1021) & 0xFFFF : (crc << 1) & 0xFFFF;
        }
        return crc;
    }
}
