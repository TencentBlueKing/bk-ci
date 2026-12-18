package com.tencent.devops.repository.service

import com.tencent.devops.repository.crypto.ScmCryptoHelper
import com.tencent.devops.repository.dao.RepositoryScmProviderDao
import com.tencent.devops.repository.dao.RepositoryWebhookSecretDao
import com.tencent.devops.repository.pojo.enums.ScmConfigStatus
import com.tencent.devops.scm.api.enums.WebhookSecretType
import com.tencent.devops.scm.spring.properties.ScmProviderProperties
import org.jooq.DSLContext
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.util.Base64

@Service
class RepositoryWebhookSecretService(
    private val dslContext: DSLContext,
    private val configService: RepositoryScmConfigService,
    private val providerDao: RepositoryScmProviderDao,
    private val secretDao: RepositoryWebhookSecretDao,
    private val crypto: ScmCryptoHelper
) {
    private val random = SecureRandom()

    fun getSecret(scmCode: String, providerCode: String, externalId: String): String? {
        require(externalId.isNotBlank() && externalId.length <= 255)
        val config = configService.get(scmCode)
        require(config.providerCode == providerCode) { "Webhook provider mismatch" }
        check(config.webhookEnabled && config.status in setOf(ScmConfigStatus.OK, ScmConfigStatus.SUCCESS)) {
            "SCM webhook is disabled or unavailable"
        }
        return when (config.providerProps.secretType()) {
            WebhookSecretType.APP -> configService.getAppWebhookSecret(config.providerProps)
            WebhookSecretType.REQUEST_HEADER -> read(scmCode, externalId)
            null -> error("Webhook secret type is not configured")
        }
    }

    /** 仅注册时允许创建；APP 的密钥由平台应用统一配置，不写入单个 Hook。 */
    fun getOrCreateSecret(scmCode: String, externalId: String, providerProperties: ScmProviderProperties): String? {
        if (checkNotNull(providerProperties.secretType()) == WebhookSecretType.APP) return null
        require(externalId.isNotBlank() && externalId.length <= 255)
        read(scmCode, externalId)?.let { return it }
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also(random::nextBytes))
        secretDao.insertIfAbsent(
            dslContext = dslContext,
            scmCode = scmCode,
            externalId = externalId,
            ciphertext = crypto.encryptSm4ButAes(secret),
            aesKeySha = crypto.currentKeySha()
        )
        // 并发注册以唯一索引选中的记录为准，不覆盖其他项目已注册的密钥。
        return checkNotNull(read(scmCode, externalId))
    }

    // 旧版代码源配置没有保存鉴权类型。
    private fun ScmProviderProperties.secretType(): WebhookSecretType? {
        webhookProperties?.secretType?.let { return it }
        val type = providerDao.get(dslContext, providerCode ?: return null)?.webhookSecretType ?: return null
        return WebhookSecretType.valueOf(type)
    }

    private fun read(scmCode: String, externalId: String): String? {
        val ciphertext = secretDao.get(dslContext, scmCode, externalId) ?: return null
        return crypto.decryptSm4OrAes(ciphertext).also { check(it.isNotBlank()) }
    }
}
