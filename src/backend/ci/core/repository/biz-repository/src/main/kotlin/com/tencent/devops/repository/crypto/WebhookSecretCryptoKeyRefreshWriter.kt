package com.tencent.devops.repository.crypto

import com.tencent.devops.common.security.crypto.CryptoKeyRefreshRow
import com.tencent.devops.common.security.crypto.CryptoKeyRefreshWriter
import com.tencent.devops.model.repository.tables.TRepositoryWebhookSecret.T_REPOSITORY_WEBHOOK_SECRET
import org.jooq.DSLContext
import org.springframework.stereotype.Service

/** 仅重加密存储的密文，不更换平台 Webhook Secret。 */
@Service
class WebhookSecretCryptoKeyRefreshWriter(
    private val dslContext: DSLContext,
    private val crypto: ScmCryptoHelper
) : CryptoKeyRefreshWriter {
    override val name = "repository-webhook-secret"

    override fun fetchBatch(limit: Int, filters: Map<String, String>): List<CryptoKeyRefreshRow> {
        with(T_REPOSITORY_WEBHOOK_SECRET) {
            val query = dslContext.select(ID, SECRET, AES_KEY_SHA).from(this)
                .where(AES_KEY_SHA.isNull.or(AES_KEY_SHA.ne(crypto.currentKeySha())))
            filters["scmCode"]?.takeIf { it.isNotBlank() }?.let { query.and(SCM_CODE.eq(it)) }
            filters["externalId"]?.takeIf { it.isNotBlank() }?.let { query.and(EXTERNAL_ID.eq(it)) }
            return query.limit(limit).fetch { Row(it.get(ID), it.get(SECRET), it.get(AES_KEY_SHA)) }
        }
    }

    override fun updateRow(row: CryptoKeyRefreshRow) {
        val current = row as Row
        with(T_REPOSITORY_WEBHOOK_SECRET) {
            dslContext.update(this)
                .set(SECRET, crypto.refreshSm4OrAes(current.ciphertext))
                .set(AES_KEY_SHA, crypto.currentKeySha())
                .where(ID.eq(current.id))
                .and(SECRET.eq(current.ciphertext))
                .execute()
        }
    }

    private class Row(val id: Long, val ciphertext: String, val sha: String?) : CryptoKeyRefreshRow {
        override fun rowKey(): String = "repository-webhook-secret:$id"
        override fun keySha(): String? = sha
    }
}
