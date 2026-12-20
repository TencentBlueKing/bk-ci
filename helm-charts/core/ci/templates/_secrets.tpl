{{/*
获取 Secret 中某个 key 的值。
configured 非空，或 autoGenerate 为 false 时，直接返回 configured（可能为空）；
否则复用已有 Secret 中的值，没有时随机生成，并在同一次渲染中保持一致。
参数：autoGenerate、configured、secretName、key、length（默认 32）、context
*/}}
{{- define "bkci.secrets.getOrGenerate" -}}
{{- $ctx := .context -}}
{{- $configured := .configured | default "" | toString -}}
{{- if or $configured (not .autoGenerate) -}}
{{- $configured -}}
{{- else -}}
{{- if not (hasKey $ctx.Values "bkciGeneratedSecrets") -}}
{{- $_ := set $ctx.Values "bkciGeneratedSecrets" dict -}}
{{- end -}}
{{- $cache := $ctx.Values.bkciGeneratedSecrets -}}
{{- $cacheKey := printf "%s/%s" .secretName .key -}}
{{- if not (hasKey $cache $cacheKey) -}}
{{- $existing := lookup "v1" "Secret" $ctx.Release.Namespace .secretName -}}
{{- if and $existing $existing.data (index $existing.data .key) -}}
{{- $_ := set $cache $cacheKey (index $existing.data .key | b64dec) -}}
{{- else -}}
{{- $_ := set $cache $cacheKey (randAlphaNum (.length | default 32 | int)) -}}
{{- end -}}
{{- end -}}
{{- index $cache $cacheKey -}}
{{- end -}}
{{- end -}}

{{/*
服务间调用白名单 token。values 中已填写则使用该值；
secret.devopsToken.autoGenerate 为 true 时，未填写则复用已有 Secret 或随机生成。
*/}}
{{- define "bkci.devopsToken.secretName" -}}
{{- printf "%s-devops-token" (include "bkci.names.fullname" .) | trunc 63 | trimSuffix "-" -}}
{{- end -}}

{{- define "bkci.devopsToken" -}}
{{- if not .Values.config -}}
{{- $_ := set .Values "config" dict -}}
{{- end -}}
{{- include "bkci.secrets.getOrGenerate" (dict
  "autoGenerate" .Values.secret.devopsToken.autoGenerate
  "configured" .Values.config.bkCiDevopsToken
  "secretName" (include "bkci.devopsToken.secretName" .)
  "key" "token"
  "context" .) -}}
{{- end -}}

{{/*
build_chart.py 会扫描 templates 下所有 define "bkci.config.<key>"，对应的 __BK_XXX__ 占位符改为 include 该模板。
模板只输出原始值，是否加 quote 由 build_chart.py 统一处理；需要在 values 中暴露时，在 base/default_env.yaml 中声明。
*/}}
{{- define "bkci.config.bkCiDevopsToken" -}}
{{- include "bkci.devopsToken" . -}}
{{- end -}}

{{/*
触发器 webhook 回调密钥，所有触发器共用一个 Secret，name 即 Secret 中的键名（小驼峰）。
values 中已填写 config.bkCi<Name>WebhookSecret 则使用该值；
secret.webhookSecrets.<name>.autoGenerate 为 true 时，未填写则复用已有 Secret 或随机生成。
密钥随注册请求保存到对端，变化会导致已注册的 webhook 全部校验失败，必须保持稳定。
用法：include "bkci.webhookSecret" (dict "name" "artifact" "context" .)
*/}}
{{- define "bkci.webhookSecret.secretName" -}}
{{- printf "%s-webhook-secrets" (include "bkci.names.fullname" .) | trunc 63 | trimSuffix "-" -}}
{{- end -}}

{{- define "bkci.webhookSecret" -}}
{{- $ctx := .context -}}
{{- if not $ctx.Values.config -}}
{{- $_ := set $ctx.Values "config" dict -}}
{{- end -}}
{{- $cfg := index ($ctx.Values.secret.webhookSecrets | default dict) .name | default dict -}}
{{- include "bkci.secrets.getOrGenerate" (dict
  "autoGenerate" (dig "autoGenerate" false $cfg)
  "configured" (index $ctx.Values.config (printf "bkCi%sWebhookSecret" (title .name)))
  "secretName" (include "bkci.webhookSecret.secretName" $ctx)
  "key" .name
  "context" $ctx) -}}
{{- end -}}

{{- define "bkci.config.bkCiArtifactWebhookSecret" -}}
{{- include "bkci.webhookSecret" (dict "name" "artifact" "context" .) -}}
{{- end -}}

{{/*
AES 加密密钥配置。旧版本密钥写死在服务配置中，升级时需要沿用集群现有密钥，存量密文才能解开。
service：服务 ConfigMap 后缀；keyPath / usedPath：application.yml 中当前密钥 / 历史密钥的点分路径；
key / usedKey：values 中 config 下的配置名。
*/}}
{{- define "bkci.aes.specs" -}}
ticketCredential:
  service: ticket
  keyPath: credential.aes-key
  usedPath: credential.used-aes-keys
  key: bkCiTicketCredentialAesKey
  usedKey: bkCiTicketCredentialUsedAesKeys
ticketCert:
  service: ticket
  keyPath: cert.aes-key
  usedPath: cert.used-aes-keys
  key: bkCiTicketCertAesKey
  usedKey: bkCiTicketCertUsedAesKeys
store:
  service: store
  keyPath: aes.aesKey
  usedPath: aes.usedAesKeys
  key: bkCiStoreAesKey
  usedKey: bkCiStoreUsedAesKeys
processCallback:
  service: process
  keyPath: project.callback.aes-key
  usedPath: project.callback.used-aes-keys
  key: bkCiProcessCallbackAesKey
  usedKey: bkCiProcessCallbackUsedAesKeys
repositoryGit:
  service: repository
  keyPath: aes.git
  usedPath: aes.used-git-keys
  key: bkCiRepositoryAesGit
  usedKey: bkCiRepositoryUsedAesGit
repositoryGithub:
  service: repository
  keyPath: aes.github
  usedPath: aes.used-github-keys
  key: bkCiRepositoryAesGithub
  usedKey: bkCiRepositoryUsedAesGithub
repositoryScmProps:
  service: repository
  keyPath: aes.scm.props
  key: bkCiRepositoryAesScmProps
auth:
  service: auth
  keyPath: aes.auth
  usedPath: aes.used-auth-keys
  key: bkCiAuthAesAuthKey
  usedKey: bkCiAuthUsedAesAuthKeys
ai:
  service: ai
  keyPath: aes.ai
  usedPath: aes.used-ai-keys
  key: bkCiAiAesKey
  usedKey: bkCiAiUsedAesKeys
{{- end -}}

{{/*
AES 当前密钥。values 中已配置则使用该值，否则沿用集群现有 ConfigMap 中的值，都没有时为空串。
参数：name（bkci.aes.specs 中的名称）、context
*/}}
{{- define "bkci.aes.currentKey" -}}
{{- $ctx := .context -}}
{{- $spec := index (include "bkci.aes.specs" $ctx | fromYaml) .name -}}
{{- $configured := index $ctx.Values.config $spec.key | default "" | toString -}}
{{- if $configured -}}
{{- $configured -}}
{{- else -}}
{{- $existing := include "bkci.aes.existingValue" (dict "service" $spec.service "path" $spec.keyPath "context" $ctx) | fromJson -}}
{{- $existing.value -}}
{{- end -}}
{{- end -}}

{{/*
AES 历史密钥列表（逗号分隔）。
合并 values 中配置的历史密钥、集群现有 ConfigMap 中的历史密钥，以及与当前密钥不同的现有密钥（包括空串），
values 中配置了新的当前密钥时，ConfigMap 中的旧密钥由此转入历史密钥。
服务端按逗号拆分历史密钥并保留空串，ConfigMap 中历史密钥为空串时同样视为空串密钥保留。
参数：name（bkci.aes.specs 中的名称）、context
*/}}
{{- define "bkci.aes.usedKeys" -}}
{{- $ctx := .context -}}
{{- $spec := index (include "bkci.aes.specs" $ctx | fromYaml) .name -}}
{{- $current := include "bkci.aes.currentKey" . -}}
{{- $keys := list -}}
{{- with index $ctx.Values.config $spec.usedKey -}}
{{- $keys = concat $keys (splitList "," (toString .)) -}}
{{- end -}}
{{- $oldUsed := include "bkci.aes.existingValue" (dict "service" $spec.service "path" $spec.usedPath "context" $ctx) | fromJson -}}
{{- if $oldUsed.found -}}
{{- $keys = concat $keys (splitList "," $oldUsed.value) -}}
{{- end -}}
{{- $oldCurrent := include "bkci.aes.existingValue" (dict "service" $spec.service "path" $spec.keyPath "context" $ctx) | fromJson -}}
{{- if and $oldCurrent.found (ne $oldCurrent.value $current) -}}
{{- $keys = append $keys $oldCurrent.value -}}
{{- end -}}
{{- without (uniq $keys) $current | join "," -}}
{{- end -}}

{{/*
读取集群现有服务 ConfigMap 中 application.yml 的配置值，输出 JSON：{"found": bool, "value": string}。
同一次渲染内按服务缓存；lookup 在 helm template、客户端 dry-run 等场景取不到集群数据，视为未找到。
参数：service、path（点分路径）、context
*/}}
{{- define "bkci.aes.existingValue" -}}
{{- $ctx := .context -}}
{{- if not (hasKey $ctx.Values "bkciExistingConfigs") -}}
{{- $_ := set $ctx.Values "bkciExistingConfigs" dict -}}
{{- end -}}
{{- $cache := $ctx.Values.bkciExistingConfigs -}}
{{- if not (hasKey $cache .service) -}}
{{- $app := dict -}}
{{- $cmName := printf "%s-%s" (include "bkci.names.fullname" $ctx) .service -}}
{{- $cm := lookup "v1" "ConfigMap" $ctx.Release.Namespace $cmName -}}
{{- if $cm -}}
{{- $cmData := $cm.data | default dict -}}
{{- if hasKey $cmData "application.yml" -}}
{{- $app = fromYaml (index $cmData "application.yml") -}}
{{- end -}}
{{- end -}}
{{- $_ := set $cache .service $app -}}
{{- end -}}
{{- $node := index $cache .service -}}
{{- $found := true -}}
{{- range $k := splitList "." (.path | default "") -}}
{{- if and $found (kindIs "map" $node) -}}
{{- if hasKey $node $k -}}
{{- $node = index $node $k -}}
{{- else -}}
{{- $found = false -}}
{{- end -}}
{{- else -}}
{{- $found = false -}}
{{- end -}}
{{- end -}}
{{- $value := "" -}}
{{- if and $found (kindIs "map" $node) -}}
{{- $found = false -}}
{{- else if and $found (not (kindIs "invalid" $node)) -}}
{{- $value = toString $node -}}
{{- end -}}
{{- dict "found" $found "value" $value | toJson -}}
{{- end -}}

{{- define "bkci.config.bkCiTicketCredentialAesKey" -}}
{{- include "bkci.aes.currentKey" (dict "name" "ticketCredential" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiTicketCredentialUsedAesKeys" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "ticketCredential" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiTicketCertAesKey" -}}
{{- include "bkci.aes.currentKey" (dict "name" "ticketCert" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiTicketCertUsedAesKeys" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "ticketCert" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiStoreAesKey" -}}
{{- include "bkci.aes.currentKey" (dict "name" "store" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiStoreUsedAesKeys" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "store" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiProcessCallbackAesKey" -}}
{{- include "bkci.aes.currentKey" (dict "name" "processCallback" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiProcessCallbackUsedAesKeys" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "processCallback" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiRepositoryAesGit" -}}
{{- include "bkci.aes.currentKey" (dict "name" "repositoryGit" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiRepositoryUsedAesGit" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "repositoryGit" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiRepositoryAesGithub" -}}
{{- include "bkci.aes.currentKey" (dict "name" "repositoryGithub" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiRepositoryUsedAesGithub" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "repositoryGithub" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiRepositoryAesScmProps" -}}
{{- include "bkci.aes.currentKey" (dict "name" "repositoryScmProps" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiAuthAesAuthKey" -}}
{{- include "bkci.aes.currentKey" (dict "name" "auth" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiAuthUsedAesAuthKeys" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "auth" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiAiAesKey" -}}
{{- include "bkci.aes.currentKey" (dict "name" "ai" "context" .) -}}
{{- end -}}

{{- define "bkci.config.bkCiAiUsedAesKeys" -}}
{{- include "bkci.aes.usedKeys" (dict "name" "ai" "context" .) -}}
{{- end -}}

