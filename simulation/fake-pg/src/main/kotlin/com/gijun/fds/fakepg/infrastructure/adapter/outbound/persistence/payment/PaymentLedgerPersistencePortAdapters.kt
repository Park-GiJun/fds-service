package com.gijun.fds.fakepg.infrastructure.adapter.outbound.persistence.payment

import com.gijun.fds.fakepg.application.port.outbound.persistence.LedgerAppendResult
import com.gijun.fds.fakepg.application.port.outbound.persistence.PaymentLedgerCommandPersistencePort
import com.gijun.fds.fakepg.application.port.outbound.persistence.PaymentLedgerQueryPersistencePort
import com.gijun.fds.fakepg.domain.payment.model.PaymentLedgerEntryModel
import java.util.UUID
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.insertIgnore
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.springframework.stereotype.Component

@Component
class PaymentLedgerQueryPersistencePortAdapter : PaymentLedgerQueryPersistencePort {
    override suspend fun findByIdempotencyKey(key: UUID): List<PaymentLedgerEntryModel> =
        PaymentLedgerTable
            .selectAll()
            .where { PaymentLedgerTable.idempotencyKey eq key }
            .map(PaymentLedgerTable::toModel)
            .toList()
}

@Component
class PaymentLedgerCommandPersistencePortAdapter : PaymentLedgerCommandPersistencePort {
    override suspend fun append(model: PaymentLedgerEntryModel): LedgerAppendResult {
        val inserted = PaymentLedgerTable.insertIgnore { PaymentLedgerTable.assign(it, model) }.insertedCount
        return if (inserted == 0) LedgerAppendResult.Conflict else LedgerAppendResult.Appended
    }
}
