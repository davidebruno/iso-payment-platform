package com.payments.iso.mapper;

import com.payments.iso.model.dto.PaymentDto;
import com.payments.iso.model.entity.Payment;
import com.payments.iso.model.enums.PaymentType;
import org.mapstruct.*;

/**
 * MapStruct mapper for converting between {@link Payment} entities and DTOs.
 *
 * <p>Uses {@link MappingConstants.ComponentModel#SPRING} so Spring injects the
 * generated implementation as a bean.
 */
@Mapper(
    componentModel = MappingConstants.ComponentModel.SPRING,
    nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE,
    unmappedTargetPolicy = ReportingPolicy.WARN
)
public interface PaymentMapper {

    // ── CreditTransferRequest → Payment ──────────────────────────────────────

    @Mapping(target = "id",                   ignore = true)
    @Mapping(target = "transactionId",        ignore = true)
    @Mapping(target = "status",               ignore = true)
    @Mapping(target = "statusReasonCode",     ignore = true)
    @Mapping(target = "settlementAmount",     ignore = true)
    @Mapping(target = "settlementCurrency",   ignore = true)
    @Mapping(target = "exchangeRate",         ignore = true)
    @Mapping(target = "settlementDate",       ignore = true)
    @Mapping(target = "creationDateTime",     ignore = true)
    @Mapping(target = "createdAt",            ignore = true)
    @Mapping(target = "updatedAt",            ignore = true)
    @Mapping(target = "createdBy",            ignore = true)
    @Mapping(target = "updatedBy",            ignore = true)
    @Mapping(target = "version",              ignore = true)
    @Mapping(source = "amount",               target = "instructedAmount")
    @Mapping(source = "debtor.name",          target = "debtorName")
    @Mapping(source = "debtor.iban",          target = "debtorIban")
    @Mapping(source = "debtor.bic",           target = "debtorBic")
    @Mapping(source = "debtor.bankName",      target = "debtorBankName")
    @Mapping(source = "creditor.name",        target = "creditorName")
    @Mapping(source = "creditor.iban",        target = "creditorIban")
    @Mapping(source = "creditor.bic",         target = "creditorBic")
    @Mapping(source = "creditor.bankName",    target = "creditorBankName")
    Payment toEntity(PaymentDto.CreditTransferRequest request);

    // ── Payment → PaymentResponse ─────────────────────────────────────────────

    @Mapping(source = "instructedAmount", target = "instructedAmount")
    PaymentDto.PaymentResponse toResponse(Payment payment);

    // ── Update Payment from patch (ignores nulls) ─────────────────────────────

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void updatePaymentFromRequest(PaymentDto.CreditTransferRequest request, @MappingTarget Payment payment);

    // ── Helper: PaymentType display name ──────────────────────────────────────

    default String paymentTypeToString(PaymentType type) {
        return type != null ? type.name() : null;
    }
}
