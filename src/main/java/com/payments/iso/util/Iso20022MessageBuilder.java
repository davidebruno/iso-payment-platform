package com.payments.iso.util;

import com.payments.iso.model.entity.Payment;
import com.payments.iso.model.enums.PaymentStatus;
import org.springframework.stereotype.Component;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Utility for generating ISO 20022 XML message strings.
 *
 * <p>Produces standards-compliant pacs.008.001.08 (Credit Transfer) and
 * pacs.002.001.10 (Payment Status Report) XML payloads.
 *
 * <p>In production, consider using a JAXB-generated model from the official
 * ISO 20022 XSD schemas (urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08).
 */
@Component
public class Iso20022MessageBuilder {

    private static final DateTimeFormatter ISO_DT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);

    // ── pacs.008.001.08 – FIToFICustomerCreditTransfer ───────────────────────

    /**
     * Builds a minimal pacs.008.001.08 XML document from a {@link Payment} entity.
     */
    public String buildPacs008(Payment p) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
                  <FIToFICstmrCdtTrf>
                    <GrpHdr>
                      <MsgId>%s</MsgId>
                      <CreDtTm>%s</CreDtTm>
                      <NbOfTxs>1</NbOfTxs>
                      <SttlmInf>
                        <SttlmMtd>CLRG</SttlmMtd>
                      </SttlmInf>
                    </GrpHdr>
                    <CdtTrfTxInf>
                      <PmtId>
                        <EndToEndId>%s</EndToEndId>
                        <TxId>%s</TxId>
                        <UETR>%s</UETR>
                      </PmtId>
                      <IntrBkSttlmAmt Ccy="%s">%s</IntrBkSttlmAmt>
                      <ChrgBr>SLEV</ChrgBr>
                      <Dbtr>
                        <Nm>%s</Nm>
                      </Dbtr>
                      <DbtrAcct>
                        <Id><IBAN>%s</IBAN></Id>
                      </DbtrAcct>
                      <DbtrAgt>
                        <FinInstnId><BICFI>%s</BICFI></FinInstnId>
                      </DbtrAgt>
                      <CdtrAgt>
                        <FinInstnId><BICFI>%s</BICFI></FinInstnId>
                      </CdtrAgt>
                      <Cdtr>
                        <Nm>%s</Nm>
                      </Cdtr>
                      <CdtrAcct>
                        <Id><IBAN>%s</IBAN></Id>
                      </CdtrAcct>
                      <RmtInf>
                        <Ustrd>%s</Ustrd>
                      </RmtInf>
                    </CdtTrfTxInf>
                  </FIToFICstmrCdtTrf>
                </Document>
                """.formatted(
                p.getMessageId(),
                ISO_DT.format(p.getCreationDateTime()),
                p.getEndToEndId(),
                p.getTransactionId(),
                p.getUetr(),
                p.getCurrency(),
                p.getInstructedAmount().toPlainString(),
                p.getDebtorName(),
                p.getDebtorIban(),
                orEmpty(p.getDebtorBic()),
                orEmpty(p.getCreditorBic()),
                p.getCreditorName(),
                p.getCreditorIban(),
                orEmpty(p.getRemittanceInfo())
        );
    }

    // ── pacs.002.001.10 – FIToFIPaymentStatusReport ──────────────────────────

    /**
     * Builds a pacs.002.001.10 status report XML document.
     */
    public String buildPacs002(Payment p, String statusReasonCode) {
        String isoStatus = toIso20022Status(p.getStatus());
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.002.001.10">
                  <FIToFIPmtStsRpt>
                    <GrpHdr>
                      <MsgId>STSRPT-%s</MsgId>
                      <CreDtTm>%s</CreDtTm>
                    </GrpHdr>
                    <TxInfAndSts>
                      <OrgnlEndToEndId>%s</OrgnlEndToEndId>
                      <OrgnlTxId>%s</OrgnlTxId>
                      <OrgnlUETR>%s</OrgnlUETR>
                      <TxSts>%s</TxSts>
                      <StsRsnInf>
                        <Rsn><Cd>%s</Cd></Rsn>
                      </StsRsnInf>
                    </TxInfAndSts>
                  </FIToFIPmtStsRpt>
                </Document>
                """.formatted(
                p.getMessageId(),
                ISO_DT.format(java.time.Instant.now()),
                p.getEndToEndId(),
                orEmpty(p.getTransactionId()),
                orEmpty(p.getUetr()),
                isoStatus,
                orEmpty(statusReasonCode)
        );
    }

    // ── camt.053.001.08 – BankToCustomerStatement (mini stub) ────────────────

    public String buildCamt053Header(String messageId, String iban, String fromDate, String toDate) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08">
                  <BkToCstmrStmt>
                    <GrpHdr>
                      <MsgId>%s</MsgId>
                      <CreDtTm>%s</CreDtTm>
                    </GrpHdr>
                    <Stmt>
                      <Id>STMT-%s</Id>
                      <Acct><Id><IBAN>%s</IBAN></Id></Acct>
                      <FrToDt>
                        <FrDtTm>%s</FrDtTm>
                        <ToDtTm>%s</ToDtTm>
                      </FrToDt>
                    </Stmt>
                  </BkToCstmrStmt>
                </Document>
                """.formatted(messageId, ISO_DT.format(java.time.Instant.now()),
                              messageId, iban, fromDate, toDate);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String toIso20022Status(PaymentStatus status) {
        return switch (status) {
            case ACCEPTED_CUSTOMER_PROFILE        -> "ACCP";
            case ACCEPTED_SETTLEMENT_COMPLETED    -> "ACSC";
            case ACCEPTED_SETTLEMENT_IN_PROCESS   -> "ACSP";
            case ACCEPTED_TECHNICAL_VALIDATION    -> "ACTC";
            case ACCEPTED_WITH_CHANGE             -> "ACWC";
            case PENDING                          -> "PDNG";
            case REJECTED                         -> "RJCT";
            case CANCELLED                        -> "CANC";
            case SETTLED                          -> "ACSC";
        };
    }

    private String orEmpty(String s) {
        return s != null ? s : "";
    }
}
