package com.tencent.devops.repository.dao

import com.tencent.devops.model.repository.tables.TRepositoryWebhookSecret.T_REPOSITORY_WEBHOOK_SECRET
import org.jooq.DSLContext
import org.springframework.stereotype.Repository

@Repository
class RepositoryWebhookSecretDao {
    fun get(dslContext: DSLContext, scmCode: String, externalId: String): String? {
        with(T_REPOSITORY_WEBHOOK_SECRET) {
            return dslContext.select(SECRET)
                .from(this)
                .where(SCM_CODE.eq(scmCode))
                .and(EXTERNAL_ID.eq(externalId))
                .fetchOne(SECRET)
        }
    }

    fun insertIfAbsent(
        dslContext: DSLContext,
        scmCode: String,
        externalId: String,
        ciphertext: String,
        aesKeySha: String
    ) {
        with(T_REPOSITORY_WEBHOOK_SECRET) {
            dslContext.insertInto(this, SCM_CODE, EXTERNAL_ID, SECRET, AES_KEY_SHA)
                .values(scmCode, externalId, ciphertext, aesKeySha)
                .onDuplicateKeyUpdate()
                .set(ID, ID)
                .execute()
        }
    }
}
