package com.tencent.devops.repository.crypto

import com.tencent.devops.common.api.util.ShaUtils
import com.tencent.devops.common.security.util.BkCryptoUtil
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

@Component
class ScmCryptoHelper(
    @Value("\${aes.scm.props}") private val aesKey: String,
    @Value("\${aes.scm.used-props-keys:}") usedKeys: String
) {
    private val usedAesKeys = BkCryptoUtil.parseAesKeys(usedKeys).filter { it.isNotBlank() }

    fun currentKeySha(): String = ShaUtils.sha256Fingerprint(aesKey)

    fun encryptSm4ButAes(content: String): String = BkCryptoUtil.encryptSm4ButAes(aesKey, content)

    fun decryptSm4OrAes(content: String): String = BkCryptoUtil.decryptSm4OrAes(aesKey, usedAesKeys, content)

    fun refreshSm4OrAes(content: String): String {
        return encryptSm4ButAes(BkCryptoUtil.decryptSm4OrAesForRefresh(aesKey, usedAesKeys, content))
    }
}
