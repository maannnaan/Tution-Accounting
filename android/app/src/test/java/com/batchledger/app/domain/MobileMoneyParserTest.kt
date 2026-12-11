package com.batchledger.app.domain

import com.batchledger.app.domain.model.MobileProvider
import com.batchledger.app.domain.sms.IncomingKind
import com.batchledger.app.domain.sms.MobileMoneyParser
import com.batchledger.app.domain.sms.ParseResult
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime

class MobileMoneyParserTest {

    private fun payment(sender: String?, body: String): ParseResult.Payment {
        val r = MobileMoneyParser.parse(sender, body)
        assertThat(r).isInstanceOf(ParseResult.Payment::class.java)
        return r as ParseResult.Payment
    }

    // ------------------------------------------------------------------ bKash

    @Test fun `bKash send money with ref`() {
        val p = payment(
            "bKash",
            "You have received Tk 1,500.00 from 01712345678. Ref M10-04. Fee Tk 0.00. Balance Tk 12,345.67. TrxID 9A7B6C5D4E at 15/03/2024 10:30",
        )
        assertThat(p.provider).isEqualTo(MobileProvider.BKASH)
        assertThat(p.kind).isEqualTo(IncomingKind.SEND_MONEY)
        assertThat(p.amountPaisa).isEqualTo(150_000)
        assertThat(p.trxId).isEqualTo("9A7B6C5D4E")
        assertThat(p.senderPhone).isEqualTo("01712345678")
        assertThat(p.rawRef).isEqualTo("M10-04")
        assertThat(p.occurredAt).isEqualTo(LocalDateTime.of(2024, 3, 15, 10, 30))
    }

    @Test fun `bKash compact format without spaces after periods`() {
        val p = payment(
            "bKash",
            "You have received Tk 500.00 from 01812345678.Ref m10-4.Fee Tk 0.00.Balance Tk 1,000.00.TrxID BFK7XYZ12Q at 01/01/2025 12:00",
        )
        assertThat(p.amountPaisa).isEqualTo(50_000)
        assertThat(p.rawRef).isEqualTo("m10-4")
        assertThat(p.trxId).isEqualTo("BFK7XYZ12Q")
        assertThat(p.senderPhone).isEqualTo("01812345678")
    }

    @Test fun `bKash merchant payment received`() {
        val p = payment(
            "bKash",
            "You have received payment Tk 2,000.00 from 01912345678. Ref: PHY-12. Fee Tk 30.00. Balance Tk 9,970.00. TrxID CBA9876XYZ at 02/02/2025 09:15",
        )
        assertThat(p.kind).isEqualTo(IncomingKind.MERCHANT_PAYMENT)
        assertThat(p.amountPaisa).isEqualTo(200_000)
        assertThat(p.rawRef).isEqualTo("PHY-12")
    }

    @Test fun `bKash without reference keeps ref null`() {
        val p = payment(
            "bKash",
            "You have received Tk 1,000.00 from 01556677889. Fee Tk 0.00. Balance Tk 3,000.00. TrxID AB12CD34EF at 05/06/2025 20:41",
        )
        assertThat(p.rawRef).isNull()
        assertThat(p.amountPaisa).isEqualTo(100_000)
    }

    @Test fun `bKash cash in from agent`() {
        val p = payment(
            "bKash",
            "Cash In Tk 2,000.00 from 01711111111 successful. Fee Tk 0.00. Balance Tk 5,000.00. TrxID 8H6G5F4D3S at 12/05/2024 18:22. Download App: https://bKa.sh/8app",
        )
        assertThat(p.kind).isEqualTo(IncomingKind.CASH_IN)
        assertThat(p.amountPaisa).isEqualTo(200_000)
        assertThat(p.trxId).isEqualTo("8H6G5F4D3S")
        assertThat(p.rawRef).isNull()
    }

    @Test fun `bKash upper case with extra spaces`() {
        val p = payment(
            "BKASH",
            "YOU HAVE RECEIVED TK  1,200 FROM 01612345678 .  REF  M10 07 . FEE TK 0.00 . BALANCE TK 4,200.00 . TRXID  DD44EE55FF AT 07/07/2025 07:07",
        )
        assertThat(p.amountPaisa).isEqualTo(120_000)
        assertThat(p.rawRef).isEqualTo("M10 07")
        assertThat(p.trxId).isEqualTo("DD44EE55FF")
        assertThat(p.senderPhone).isEqualTo("01612345678")
    }

    @Test fun `bKash lakh grouping`() {
        val p = payment(
            "bKash",
            "You have received Tk 1,00,000.00 from 01712345678. Ref HSC26-15. Fee Tk 0.00. Balance Tk 1,50,000.00. TrxID LK90PO87IU at 10/01/2025 08:00",
        )
        assertThat(p.amountPaisa).isEqualTo(10_000_000)
        assertThat(p.rawRef).isEqualTo("HSC26-15")
    }

    @Test fun `bKash ref with name and lowercase trx`() {
        val p = payment(
            "bKash",
            "You have received Tk 800 from 01712345678. Ref M10-04 Rahim. Fee Tk 0.00. Balance Tk 800.00. TrxID ab12cd34ef at 01/02/2025 09:00",
        )
        assertThat(p.rawRef).isEqualTo("M10-04 Rahim")
        assertThat(p.trxId).isEqualTo("AB12CD34EF")
        assertThat(p.amountPaisa).isEqualTo(80_000)
    }

    @Test fun `ref starting with No is not mistaken for a label`() {
        val p = payment(
            "bKash",
            "You have received Tk 800.00 from 01712345678. Ref Nov fee M10-04. Fee Tk 0.00. Balance Tk 800.00. TrxID NV12CD34EF at 01/11/2025 09:00",
        )
        assertThat(p.rawRef).isEqualTo("Nov fee M10-04")
    }

    @Test fun `line break inside another field does not break parsing`() {
        val p = payment(
            "bKash",
            "You have received Tk 1,500.00 from 01712345678. Ref M10-04. Fee Tk 0.00. Balance Tk 2,0\n00.00. TrxID 9A7B6C5D4F at 15/03/2024 10:30",
        )
        assertThat(p.amountPaisa).isEqualTo(150_000)
        assertThat(p.trxId).isEqualTo("9A7B6C5D4F")
    }

    @Test fun `bKash outgoing messages are ignored`() {
        listOf(
            "Send Money Tk 500.00 to 01712345678 successful. Ref rent. Fee Tk 5.00. Balance Tk 1,000.00. TrxID ZZ11YY22XX at 01/01/2025 10:00",
            "Cash Out Tk 1,000.00 to 01799999999 successful. Fee Tk 18.50. Balance Tk 500.00. TrxID QQ11WW22EE at 01/01/2025 10:00",
            "Payment Tk 450.00 to Daraz successful. Fee Tk 0.00. Balance Tk 550.00. TrxID PP11OO22II at 01/01/2025 10:00",
            "Your bKash verification code is 123456. It will expire in 2 minutes.",
            "Mobile Recharge Tk 50.00 to 01712345678 successful. Balance Tk 100.00. TrxID RR11TT22YY at 01/01/2025 10:00",
        ).forEach { body ->
            assertThat(MobileMoneyParser.parse("bKash", body)).isInstanceOf(ParseResult.NotIncoming::class.java)
        }
    }

    @Test fun `cashback is not a fee payment`() {
        val r = MobileMoneyParser.parse(
            "bKash",
            "You have received Tk 20.00 cashback for payment to XYZ Shop. Balance Tk 120.00. TrxID CB11CB22CB at 01/01/2025 10:00",
        )
        assertThat(r).isInstanceOf(ParseResult.NotIncoming::class.java)
    }

    @Test fun `incoming without TrxID is incomplete, not dropped`() {
        val r = MobileMoneyParser.parse("bKash", "You have received Tk 500.00 from 01712345678. Ref M10-04.")
        assertThat(r).isInstanceOf(ParseResult.Incomplete::class.java)
        r as ParseResult.Incomplete
        assertThat(r.amountPaisa).isEqualTo(50_000)
        assertThat(r.rawRef).isEqualTo("M10-04")
    }

    // ------------------------------------------------------------------ Nagad

    @Test fun `Nagad money received multi-line`() {
        val p = payment(
            "NAGAD",
            "Money Received.\nAmount: Tk 500.00\nSender: 01712345678\nRef: M10-04\nTxnID: 71A2B3C4\nBalance: Tk 1,500.00\n14/03/2024 21:15",
        )
        assertThat(p.provider).isEqualTo(MobileProvider.NAGAD)
        assertThat(p.kind).isEqualTo(IncomingKind.SEND_MONEY)
        assertThat(p.amountPaisa).isEqualTo(50_000)
        assertThat(p.trxId).isEqualTo("71A2B3C4")
        assertThat(p.senderPhone).isEqualTo("01712345678")
        assertThat(p.rawRef).isEqualTo("M10-04")
        assertThat(p.occurredAt).isEqualTo(LocalDateTime.of(2024, 3, 14, 21, 15))
    }

    @Test fun `Nagad amount without decimals and spaced ref`() {
        val p = payment(
            "Nagad",
            "Money Received.\r\nAmount: Tk 1,200\r\nSender: 01812345678\r\nRef: m10 04\r\nTxnID: 73KD9F2A\r\nBalance: Tk 3,456.78\r\n12/12/2024 10:12",
        )
        assertThat(p.amountPaisa).isEqualTo(120_000)
        assertThat(p.rawRef).isEqualTo("m10 04")
    }

    @Test fun `Nagad cash in via uddokta`() {
        val p = payment(
            "NAGAD",
            "Cash In Received.\nAmount: Tk 1,000.00\nUddokta: 01811111111\nTxnID: 74ABCD12\nBalance: Tk 2,000.00\n10/10/2024 16:45",
        )
        assertThat(p.kind).isEqualTo(IncomingKind.CASH_IN)
        assertThat(p.senderPhone).isEqualTo("01811111111")
        assertThat(p.rawRef).isNull()
    }

    @Test fun `Nagad merchant payment received`() {
        val p = payment(
            "NAGAD",
            "Payment Received.\nAmount: Tk 1,500.00\nCustomer: 01700000000\nRef: CHEM-3\nTxnID: 77EF5566\nBalance: Tk 10,000.00\n01/02/2025 11:30",
        )
        assertThat(p.kind).isEqualTo(IncomingKind.MERCHANT_PAYMENT)
        assertThat(p.rawRef).isEqualTo("CHEM-3")
        assertThat(p.senderPhone).isEqualTo("01700000000")
    }

    @Test fun `Nagad single-line variant`() {
        val p = payment(
            "NAGAD",
            "Money Received. Amount: Tk 700.00 Sender: 01700112233 Ref: ENG9-11 TxnID: 78GH7788 Balance: Tk 7,700.00 03/03/2025 13:13",
        )
        assertThat(p.amountPaisa).isEqualTo(70_000)
        assertThat(p.rawRef).isEqualTo("ENG9-11")
        assertThat(p.trxId).isEqualTo("78GH7788")
    }

    @Test fun `Nagad money sent is ignored`() {
        val r = MobileMoneyParser.parse(
            "NAGAD",
            "Money Sent.\nAmount: Tk 300.00\nReceiver: 01712345678\nRef: lunch\nTxnID: 76ABCD34\nFee: Tk 0.00\nBalance: Tk 600.00\n01/01/2025 10:00",
        )
        assertThat(r).isInstanceOf(ParseResult.NotIncoming::class.java)
    }

    // ------------------------------------------------------------------ sender handling

    @Test fun `official sender check is exact and case-insensitive`() {
        assertThat(MobileMoneyParser.isOfficialSender("bKash")).isTrue()
        assertThat(MobileMoneyParser.isOfficialSender("NAGAD")).isTrue()
        assertThat(MobileMoneyParser.isOfficialSender(" Nagad ")).isTrue()
        assertThat(MobileMoneyParser.isOfficialSender("01712345678")).isFalse()
        assertThat(MobileMoneyParser.isOfficialSender("bKash-Offer")).isFalse()
        assertThat(MobileMoneyParser.isOfficialSender(null)).isFalse()
    }

    @Test fun `pasted text without sender infers provider from body`() {
        val p = payment(
            null,
            "You have received Tk 600.00 from 01712345678. Ref M10-04. Fee Tk 0.00. Balance Tk 600.00. TrxID PS12PS34PS at 01/02/2025 09:00",
        )
        assertThat(p.provider).isEqualTo(MobileProvider.BKASH)
        val n = payment(null, "Money Received.\nAmount: Tk 500.00\nSender: 01712345678\nTxnID: 79AB12CD\nBalance: Tk 900.00")
        assertThat(n.provider).isEqualTo(MobileProvider.NAGAD)
    }
}
