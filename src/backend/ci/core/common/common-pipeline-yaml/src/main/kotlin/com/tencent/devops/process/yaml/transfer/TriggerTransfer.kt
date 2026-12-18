/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.process.yaml.transfer

import com.tencent.devops.common.api.enums.RepositoryType
import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.api.enums.TriggerRepositoryType
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.TapdEventType
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.ElementAdditionalOptions
import com.tencent.devops.common.pipeline.pojo.element.RunCondition
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeGitWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeGithubWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeGitlabWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeP4WebHookTriggerData
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeP4WebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeP4WebHookTriggerInput
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeSVNWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeScmGitWebHookTriggerData
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeScmGitWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeScmGitWebHookTriggerInput
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeScmSvnWebHookTriggerData
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeScmSvnWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeScmSvnWebHookTriggerInput
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeTGitWebHookTriggerData
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeTGitWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.CodeTGitWebHookTriggerInput
import com.tencent.devops.common.pipeline.pojo.element.trigger.ManualTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.RemoteTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.TapdWebHookTriggerData
import com.tencent.devops.common.pipeline.pojo.element.trigger.TapdWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.TapdWebHookTriggerInput
import com.tencent.devops.common.pipeline.pojo.element.trigger.TimerTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.enums.CodeEventType
import com.tencent.devops.common.pipeline.pojo.element.trigger.enums.PathFilterType
import com.tencent.devops.common.pipeline.pojo.element.trigger.enums.TimerNodeType
import com.tencent.devops.common.webhook.enums.code.tgit.TGitMrEventAction
import com.tencent.devops.common.webhook.enums.code.tgit.TGitPushActionType
import com.tencent.devops.process.yaml.transfer.VariableDefault.nullIfDefault
import com.tencent.devops.process.yaml.transfer.aspect.PipelineTransferAspectWrapper
import com.tencent.devops.process.yaml.transfer.inner.TransferCreator
import com.tencent.devops.process.yaml.transfer.pojo.WebHookTriggerElementChanger
import com.tencent.devops.process.yaml.transfer.pojo.YamlTransferInput
import com.tencent.devops.process.yaml.v3.models.on.CustomFilter
import com.tencent.devops.process.yaml.v3.models.on.EnableType
import com.tencent.devops.process.yaml.v3.models.on.IssueRule
import com.tencent.devops.process.yaml.v3.models.on.MrRule
import com.tencent.devops.process.yaml.v3.models.on.NoteRule
import com.tencent.devops.process.yaml.v3.models.on.PushRule
import com.tencent.devops.process.yaml.v3.models.on.ReviewRule
import com.tencent.devops.process.yaml.v3.models.on.TagRule
import com.tencent.devops.process.yaml.v3.models.on.TapdRule
import com.tencent.devops.process.yaml.v3.models.on.TriggerOn
import com.tencent.devops.scm.api.enums.EventAction
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component

@Component
class TriggerTransfer @Autowired(required = false) constructor(
    val client: Client,
    @Autowired(required = false)
    val creator: TransferCreator,
    val transferCache: TransferCacheService
) {
    companion object {
        private val logger = LoggerFactory.getLogger(TriggerTransfer::class.java)
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerGit(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val repositoryType = if (triggerOn.repoName.isNullOrBlank()) {
            TriggerRepositoryType.SELF
        } else {
            TriggerRepositoryType.NAME
        }
        triggerOn.push?.let { push ->
            elementQueue.add(
                CodeGitWebHookTriggerElement(
                    stepId = push.id,
                    name = push.name ?: "Git事件触发",
                    branchName = push.branches.nonEmptyOrNull()?.join(),
                    excludeBranchName = push.branchesIgnore.nonEmptyOrNull()?.join(),
                    includePaths = push.paths.nonEmptyOrNull()?.join(),
                    excludePaths = push.pathsIgnore.nonEmptyOrNull()?.join(),
                    includeUsers = push.users,
                    excludeUsers = push.usersIgnore,
                    pathFilterType = push.pathFilterType?.let { PathFilterType.valueOf(it) }
                        ?: PathFilterType.NamePrefixFilter,
                    eventType = CodeEventType.PUSH,
                    includePushAction = push.action ?: listOf(
                        TGitPushActionType.PUSH_FILE.value,
                        TGitPushActionType.NEW_BRANCH.value
                    ),
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName,
                    enableThirdFilter = !push.custom?.url.isNullOrBlank(),
                    thirdUrl = push.custom?.url,
                    thirdSecretToken = push.custom?.credentials
                ).checkTriggerElementEnable(push.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.tag?.let { tag ->
            elementQueue.add(
                CodeGitWebHookTriggerElement(
                    stepId = tag.id,
                    name = tag.name ?: "Git事件触发",
                    tagName = tag.tags.nonEmptyOrNull()?.join(),
                    excludeTagName = tag.tagsIgnore.nonEmptyOrNull()?.join(),
                    fromBranches = tag.fromBranches.nonEmptyOrNull()?.join(),
                    includeUsers = tag.users,
                    excludeUsers = tag.usersIgnore,
                    eventType = CodeEventType.TAG_PUSH,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName,
                    includeTagAction = tag.action
                ).checkTriggerElementEnable(tag.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.mr?.let { mr ->
            elementQueue.add(
                convertGitTriggerElement(mr, false, repositoryType, triggerOn.repoName)
            )
        }

        triggerOn.mrMerged?.let { mr ->
            elementQueue.add(
                convertGitTriggerElement(mr, true, repositoryType, triggerOn.repoName)
            )
        }

        triggerOn.review?.let { review ->
            elementQueue.add(
                CodeGitWebHookTriggerElement(
                    stepId = review.id,
                    name = review.name ?: "Git事件触发",
                    includeCrState = review.states,
                    includeCrTypes = review.types,
                    eventType = CodeEventType.REVIEW,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(review.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.issue?.let { issue ->
            elementQueue.add(
                CodeGitWebHookTriggerElement(
                    stepId = issue.id,
                    name = issue.name ?: "Git事件触发",
                    includeIssueAction = issue.action,
                    eventType = CodeEventType.ISSUES,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(issue.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.note?.let { note ->
            elementQueue.add(
                CodeGitWebHookTriggerElement(
                    stepId = note.id,
                    name = note.name ?: "Git事件触发",
                    includeNoteTypes = note.types?.map {
                        when (it) {
                            "commit" -> "Commit"
                            "merge_request" -> "Review"
                            "issue" -> "Issue"
                            else -> it
                        }
                    },
                    includeNoteComment = note.comment.nonEmptyOrNull()?.join(),
                    eventType = CodeEventType.NOTE,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(note.enable).apply {
                    version = "2.*"
                }
            )
        }
    }

    @Suppress("ComplexMethod")
    fun git2YamlTriggerOn(
        elements: List<WebHookTriggerElementChanger>,
        projectId: String,
        aspectWrapper: PipelineTransferAspectWrapper,
        defaultName: String
    ): List<TriggerOn> {
        val res = mutableMapOf<Triple<String?, String, Int>, TriggerOn>()
        val indexName = mutableMapOf<Triple<String?, String, CodeEventType?>, Int>()
        elements.forEach { git ->
            val name = when (git.repositoryType) {
                TriggerRepositoryType.ID -> git.repositoryHashId ?: ""
                TriggerRepositoryType.NAME -> git.repositoryName ?: ""
                TriggerRepositoryType.SELF -> "self"
                else -> ""
            }
            val repoName = when (name) {
                git.repositoryHashId -> transferCache.getGitRepository(projectId, RepositoryType.ID, name)
                    ?.aliasName ?: "unknown"

                git.repositoryName -> name
                /* self 或其他状况为 null*/
                else -> null
            }
            // 仅合并同一代码源、同一仓库的不同事件，重复事件按序号分开。
            val eventKey = Triple(git.scmCode, name, git.eventType)
            val index = indexName[eventKey] ?: 0
            val nowExist = res.getOrPut(Triple(git.scmCode, name, index)) {
                TriggerOn(repoName = repoName, scmCode = git.scmCode)
            }
            indexName[eventKey] = index + 1
            when (git.eventType) {
                CodeEventType.PUSH -> nowExist.push = PushRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    branches = git.branchName?.disjoin(),
                    branchesIgnore = git.excludeBranchName?.disjoin(),
                    paths = git.includePaths?.disjoin(),
                    pathsIgnore = git.excludePaths?.disjoin(),
                    users = git.includeUsers.nonEmptyOrNull(),
                    usersIgnore = git.excludeUsers.nonEmptyOrNull(),
                    pathFilterType = git.pathFilterType?.name.nullIfDefault(PathFilterType.NamePrefixFilter.name),
                    action = git.includePushAction,
                    custom = if (git.enableThirdFilter == true) CustomFilter(
                        url = git.thirdUrl,
                        credentials = git.thirdSecretToken
                    ) else null
                )

                CodeEventType.TAG_PUSH -> nowExist.tag = TagRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    tags = git.tagName?.disjoin(),
                    tagsIgnore = git.excludeTagName?.disjoin(),
                    fromBranches = git.fromBranches?.disjoin(),
                    users = git.includeUsers.nonEmptyOrNull(),
                    usersIgnore = git.excludeUsers.nonEmptyOrNull(),
                    action = git.includeTagAction
                )

                CodeEventType.MERGE_REQUEST -> nowExist.mr = MrRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    targetBranches = git.branchName?.disjoin(),
                    targetBranchesIgnore = git.excludeBranchName?.disjoin(),
                    sourceBranches = git.includeSourceBranchName?.disjoin(),
                    sourceBranchesIgnore = git.excludeSourceBranchName?.disjoin(),
                    paths = git.includePaths?.disjoin(),
                    pathsIgnore = git.excludePaths?.disjoin(),
                    users = git.includeUsers.nonEmptyOrNull(),
                    usersIgnore = git.excludeUsers.nonEmptyOrNull(),
                    blockMr = git.block.nullIfDefault(false),
                    webhookQueue = git.webhookQueue.nullIfDefault(false),
                    reportCommitCheck = git.enableCheck.nullIfDefault(true),
                    reportQualityResults = git.enableQualityReport.nullIfDefault(true),
                    pathFilterType = git.pathFilterType?.name.nullIfDefault(PathFilterType.NamePrefixFilter.name),
                    action = git.includeMrAction,
                    custom = if (git.enableThirdFilter == true) CustomFilter(
                        url = git.thirdUrl,
                        credentials = git.thirdSecretToken
                    ) else null,
                    skipWip = git.skipWip.nullIfDefault(false),
                    labels = git.includeLabels?.disjoin(),
                    labelsIgnore = git.excludeLabels?.disjoin()
                )
                CodeEventType.MERGE_REQUEST_ACCEPT -> nowExist.mrMerged = MrRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    targetBranches = git.branchName?.disjoin(),
                    targetBranchesIgnore = git.excludeBranchName?.disjoin(),
                    sourceBranches = git.includeSourceBranchName?.disjoin(),
                    sourceBranchesIgnore = git.excludeSourceBranchName?.disjoin(),
                    paths = git.includePaths?.disjoin(),
                    pathsIgnore = git.excludePaths?.disjoin(),
                    users = git.includeUsers.nonEmptyOrNull(),
                    usersIgnore = git.excludeUsers.nonEmptyOrNull(),
                    reportCommitCheck = git.enableCheck.nullIfDefault(true),
                    reportQualityResults = git.enableQualityReport.nullIfDefault(true),
                    pathFilterType = git.pathFilterType?.name.nullIfDefault(PathFilterType.NamePrefixFilter.name),
                    skipWip = git.skipWip.nullIfDefault(false),
                    labels = git.includeLabels?.disjoin(),
                    labelsIgnore = git.excludeLabels?.disjoin()
                )

                CodeEventType.REVIEW -> nowExist.review = ReviewRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    states = git.includeCrState,
                    types = git.includeCrTypes
                )

                CodeEventType.ISSUES -> nowExist.issue = IssueRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    action = git.includeIssueAction,
                    assignees = git.includeAssignees?.disjoin(),
                    assigneesIgnore = git.excludeAssignees?.disjoin(),
                    usersIgnore = git.excludeUsers.nonEmptyOrNull(),
                    labels = git.includeLabels?.disjoin(),
                    labelsIgnore = git.excludeLabels?.disjoin()
                )

                CodeEventType.NOTE -> nowExist.note = NoteRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    types = git.includeNoteTypes?.map {
                        when (it) {
                            "Commit" -> "commit"
                            "Review" -> "merge_request"
                            "Issue" -> "issue"
                            else -> it
                        }
                    },
                    comment = git.includeNoteComment?.disjoin()
                )

                CodeEventType.POST_COMMIT -> nowExist.push = PushRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    branches = null,
                    paths = git.includePaths?.disjoin(),
                    pathsIgnore = git.excludePaths?.disjoin(),
                    users = git.includeUsers.nonEmptyOrNull(),
                    usersIgnore = git.excludeUsers.nonEmptyOrNull(),
                    pathFilterType = git.pathFilterType?.name.nullIfDefault(PathFilterType.NamePrefixFilter.name)
                )

                in CodeEventType.CODE_P4_EVENTS -> {
                    buildP4TriggerOn(
                        codeEventType = git.eventType,
                        triggerOn = nowExist,
                        rule = PushRule(
                            id = git.id,
                            name = git.name.nullIfDefault(defaultName),
                            enable = git.enable.nullIfDefault(true),
                            branches = null,
                            branchesIgnore = null,
                            paths = git.includePaths?.disjoin(),
                            pathsIgnore = git.excludePaths?.disjoin()
                        )
                    )
                }

                CodeEventType.PULL_REQUEST -> nowExist.mr = MrRule(
                    id = git.id,
                    name = git.name.nullIfDefault(defaultName),
                    enable = git.enable.nullIfDefault(true),
                    targetBranches = git.branchName?.disjoin(),
                    targetBranchesIgnore = git.excludeBranchName?.disjoin(),
                    sourceBranches = git.includeSourceBranchName?.disjoin(),
                    sourceBranchesIgnore = git.excludeSourceBranchName?.disjoin(),
                    paths = git.includePaths?.disjoin(),
                    pathsIgnore = git.excludePaths?.disjoin(),
                    users = git.includeUsers.nonEmptyOrNull(),
                    usersIgnore = git.excludeUsers.nonEmptyOrNull(),
                    assignees = git.includeAssignees?.disjoin(),
                    assigneesIgnore = git.excludeAssignees?.disjoin(),
                    pathFilterType = git.pathFilterType?.name.nullIfDefault(PathFilterType.NamePrefixFilter.name),
                    action = git.includeMrAction,
                    labels = git.includeLabels?.disjoin(),
                    labelsIgnore = git.excludeLabels?.disjoin()
                )

                else -> {}
            }
            aspectWrapper.setYamlTriggerOn(nowExist, PipelineTransferAspectWrapper.AspectType.AFTER)
        }
        return res.values.toList()
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerTGit(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val repositoryType = if (triggerOn.repoName.isNullOrBlank()) {
            TriggerRepositoryType.SELF
        } else {
            TriggerRepositoryType.NAME
        }
        triggerOn.push?.let { push ->
            elementQueue.add(
                CodeTGitWebHookTriggerElement(
                    stepId = push.id,
                    name = push.name ?: "TGit事件触发",
                    data = CodeTGitWebHookTriggerData(
                        input = CodeTGitWebHookTriggerInput(
                            branchName = push.branches.nonEmptyOrNull()?.join(),
                            excludeBranchName = push.branchesIgnore.nonEmptyOrNull()?.join(),
                            includePaths = push.paths.nonEmptyOrNull()?.join(),
                            excludePaths = push.pathsIgnore.nonEmptyOrNull()?.join(),
                            includeUsers = push.users,
                            excludeUsers = push.usersIgnore,
                            pathFilterType = push.pathFilterType?.let { PathFilterType.valueOf(it) }
                                ?: PathFilterType.NamePrefixFilter,
                            eventType = CodeEventType.PUSH,
                            includePushAction = push.action ?: listOf(
                                TGitPushActionType.PUSH_FILE.value,
                                TGitPushActionType.NEW_BRANCH.value
                            ),
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName
                        )
                    )
                ).checkTriggerElementEnable(push.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.tag?.let { tag ->
            elementQueue.add(
                CodeTGitWebHookTriggerElement(
                    stepId = tag.id,
                    name = tag.name ?: "TGit事件触发",
                    data = CodeTGitWebHookTriggerData(
                        input = CodeTGitWebHookTriggerInput(
                            tagName = tag.tags.nonEmptyOrNull()?.join(),
                            excludeTagName = tag.tagsIgnore.nonEmptyOrNull()?.join(),
                            fromBranches = tag.fromBranches.nonEmptyOrNull()?.join(),
                            includeUsers = tag.users,
                            excludeUsers = tag.usersIgnore,
                            eventType = CodeEventType.TAG_PUSH,
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName,
                            includeTagAction = tag.action
                        )
                    )
                ).checkTriggerElementEnable(tag.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.mr?.let { mr ->
            elementQueue.add(
                convertTGitTriggerElement(mr, false, repositoryType, triggerOn.repoName)
            )
        }

        triggerOn.mrMerged?.let { mr ->
            elementQueue.add(
                convertTGitTriggerElement(mr, true, repositoryType, triggerOn.repoName)
            )
        }

        triggerOn.review?.let { review ->
            elementQueue.add(
                CodeTGitWebHookTriggerElement(
                    stepId = review.id,
                    name = review.name ?: "TGit事件触发",
                    data = CodeTGitWebHookTriggerData(
                        input = CodeTGitWebHookTriggerInput(
                            includeCrState = review.states,
                            includeCrTypes = review.types,
                            eventType = CodeEventType.REVIEW,
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName
                        )
                    )
                ).checkTriggerElementEnable(review.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.issue?.let { issue ->
            elementQueue.add(
                CodeTGitWebHookTriggerElement(
                    stepId = issue.id,
                    name = issue.name ?: "TGit事件触发",
                    data = CodeTGitWebHookTriggerData(
                        input = CodeTGitWebHookTriggerInput(
                            includeIssueAction = issue.action,
                            eventType = CodeEventType.ISSUES,
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName
                        )
                    )
                ).checkTriggerElementEnable(issue.enable).apply {
                    version = "2.*"
                }
            )
        }

        triggerOn.note?.let { note ->
            elementQueue.add(
                CodeTGitWebHookTriggerElement(
                    stepId = note.id,
                    name = note.name ?: "TGit事件触发",
                    data = CodeTGitWebHookTriggerData(
                        input = CodeTGitWebHookTriggerInput(
                            includeNoteTypes = note.types?.map {
                                when (it) {
                                    "commit" -> "Commit"
                                    "merge_request" -> "Review"
                                    "issue" -> "Issue"
                                    else -> it
                                }
                            },
                            includeNoteComment = note.comment.nonEmptyOrNull()?.join(),
                            eventType = CodeEventType.NOTE,
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName
                        )
                    )
                ).checkTriggerElementEnable(note.enable).apply {
                    version = "2.*"
                }
            )
        }
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerGithub(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val repositoryType = if (triggerOn.repoName.isNullOrBlank()) {
            TriggerRepositoryType.SELF
        } else {
            TriggerRepositoryType.NAME
        }
        triggerOn.push?.let { push ->
            elementQueue.add(
                CodeGithubWebHookTriggerElement(
                    stepId = push.id,
                    name = push.name ?: "GitHub事件触发",
                    branchName = push.branches.nonEmptyOrNull()?.join(),
                    excludeBranchName = push.branchesIgnore.nonEmptyOrNull()?.join(),
                    includePaths = push.paths.nonEmptyOrNull()?.join(),
                    excludePaths = push.pathsIgnore.nonEmptyOrNull()?.join(),
                    includeUsers = push.users.nonEmptyOrNull()?.join(),
                    excludeUsers = push.usersIgnore.nonEmptyOrNull()?.join(),
                    pathFilterType = push.pathFilterType?.let { PathFilterType.valueOf(it) }
                        ?: PathFilterType.NamePrefixFilter,
                    eventType = CodeEventType.PUSH,
                    // todo action
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(push.enable)
            )
        }

        triggerOn.tag?.let { tag ->
            elementQueue.add(
                CodeGithubWebHookTriggerElement(
                    stepId = tag.id,
                    name = tag.name ?: "GitHub事件触发",
                    tagName = tag.tags.nonEmptyOrNull()?.join(),
                    excludeTagName = tag.tagsIgnore.nonEmptyOrNull()?.join(),
                    fromBranches = tag.fromBranches.nonEmptyOrNull()?.join(),
                    includeUsers = tag.users.nonEmptyOrNull()?.join(),
                    excludeUsers = tag.usersIgnore.nonEmptyOrNull()?.join(),
                    eventType = CodeEventType.TAG_PUSH,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(tag.enable)
            )
        }

        triggerOn.mr?.let { mr ->
            elementQueue.add(
                CodeGithubWebHookTriggerElement(
                    stepId = mr.id,
                    name = mr.name ?: "GitHub事件触发",
                    branchName = mr.targetBranches.nonEmptyOrNull()?.join(),
                    excludeBranchName = mr.targetBranchesIgnore.nonEmptyOrNull()?.join(),
                    includeSourceBranchName = mr.sourceBranches.nonEmptyOrNull()?.join(),
                    excludeSourceBranchName = mr.sourceBranchesIgnore.nonEmptyOrNull()?.join(),
                    includePaths = mr.paths.nonEmptyOrNull()?.join(),
                    excludePaths = mr.pathsIgnore.nonEmptyOrNull()?.join(),
                    includeUsers = mr.users.nonEmptyOrNull()?.join(),
                    excludeUsers = mr.usersIgnore.nonEmptyOrNull()?.join(),
                    includeAssignees = mr.assignees.nonEmptyOrNull()?.join(),
                    excludeAssignees = mr.assigneesIgnore.nonEmptyOrNull()?.join(),
                    webhookQueue = mr.webhookQueue,
                    enableCheck = mr.reportCommitCheck,
                    pathFilterType = mr.pathFilterType?.let { PathFilterType.valueOf(it) }
                        ?: PathFilterType.NamePrefixFilter,
                    includeMrAction = mr.action,
                    eventType = CodeEventType.PULL_REQUEST,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName,
                    includeLabels = mr.labels.nonEmptyOrNull()?.join(),
                    excludeLabels = mr.labelsIgnore.nonEmptyOrNull()?.join()
                ).checkTriggerElementEnable(mr.enable)
            )
        }

        triggerOn.review?.let { review ->
            elementQueue.add(
                CodeGithubWebHookTriggerElement(
                    stepId = review.id,
                    name = review.name ?: "GitHub事件触发",
                    includeCrState = review.states,
                    includeCrTypes = review.types,
                    eventType = CodeEventType.REVIEW,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(review.enable)
            )
        }

        triggerOn.issue?.let { issue ->
            elementQueue.add(
                CodeGithubWebHookTriggerElement(
                    stepId = issue.id,
                    name = issue.name ?: "GitHub事件触发",
                    includeIssueAction = issue.action,
                    includeAssignees = issue.assignees.nonEmptyOrNull()?.join(),
                    excludeAssignees = issue.assigneesIgnore.nonEmptyOrNull()?.join(),
                    excludeUsers = issue.usersIgnore.nonEmptyOrNull()?.join(),
                    includeLabels = issue.labels.nonEmptyOrNull()?.join(),
                    excludeLabels = issue.labelsIgnore.nonEmptyOrNull()?.join(),
                    eventType = CodeEventType.ISSUES,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(issue.enable)
            )
        }

        triggerOn.note?.let { note ->
            elementQueue.add(
                CodeGithubWebHookTriggerElement(
                    stepId = note.id,
                    name = note.name ?: "GitHub事件触发",
                    includeNoteTypes = note.types?.map {
                        when (it) {
                            "commit" -> "Commit"
                            "merge_request" -> "Review"
                            "issue" -> "Issue"
                            else -> it
                        }
                    },
                    includeNoteComment = note.comment.nonEmptyOrNull()?.join(),
                    eventType = CodeEventType.NOTE,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(note.enable)
            )
        }
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerSvn(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val repositoryType = if (triggerOn.repoName.isNullOrBlank()) {
            TriggerRepositoryType.SELF
        } else {
            TriggerRepositoryType.NAME
        }
        triggerOn.push?.let { push ->
            elementQueue.add(
                CodeSVNWebHookTriggerElement(
                    stepId = push.id,
                    name = push.name ?: "SVN事件触发",
                    relativePath = push.paths.nonEmptyOrNull()?.join(),
                    excludePaths = push.pathsIgnore.nonEmptyOrNull()?.join(),
                    includeUsers = push.users,
                    excludeUsers = push.usersIgnore.nonEmptyOrNull(),
                    pathFilterType = push.pathFilterType?.let { PathFilterType.valueOf(it) }
                        ?: PathFilterType.NamePrefixFilter,
                    // todo action
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(push.enable)
            )
        }
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerP4(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        with(triggerOn) {
            val repositoryType = if (repoName.isNullOrBlank()) {
                TriggerRepositoryType.SELF
            } else {
                TriggerRepositoryType.NAME
            }
            elementQueue.addAll(
                listOfNotNull(
                    buildP4TriggerElement(push, CodeEventType.CHANGE_COMMIT, repositoryType, repoName),
                    buildP4TriggerElement(changeCommit, CodeEventType.CHANGE_COMMIT, repositoryType, repoName),
                    buildP4TriggerElement(changeContent, CodeEventType.CHANGE_CONTENT, repositoryType, repoName),
                    buildP4TriggerElement(changeSubmit, CodeEventType.CHANGE_SUBMIT, repositoryType, repoName),
                    buildP4TriggerElement(shelveCommit, CodeEventType.SHELVE_COMMIT, repositoryType, repoName),
                    buildP4TriggerElement(shelveSubmit, CodeEventType.SHELVE_SUBMIT, repositoryType, repoName)
                )
            )
        }
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerBase(yamlInput: YamlTransferInput, triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        triggerOn.manual?.let { manual ->
            elementQueue.add(
                ManualTriggerElement(
                    name = manual.name ?: "手动触发",
                    stepId = manual.id,
                    canElementSkip = manual.canElementSkip,
                    useLatestParameters = manual.useLatestParameters
                ).apply {
                    this.additionalOptions = ElementAdditionalOptions(enable = manual.enable ?: true)
                }
            )
        }

        triggerOn.schedules?.let { schedule ->
            schedule.forEach { timer ->
                val repositoryType = when {
                    !timer.repoId.isNullOrBlank() ->
                        TriggerRepositoryType.ID

                    !timer.repoName.isNullOrBlank() ->
                        TriggerRepositoryType.NAME

                    timer.repoType == TriggerRepositoryType.NONE.name ->
                        null
                    // code -> ui,默认监听PAC代码库
                    else -> TriggerRepositoryType.SELF
                }
                elementQueue.add(
                    TimerTriggerElement(
                        stepId = timer.id,
                        name = timer.name ?: "定时触发",
                        repositoryType = repositoryType,
                        repoHashId = timer.repoId,
                        repoName = timer.repoName,
                        branches = timer.branches?.takeIf { timer.yamlBranch.isNullOrBlank() },
                        yamlBranch = timer.yamlBranch,
                        newExpression = timer.newExpression,
                        advanceExpression = timer.advanceExpression,
                        noScm = timer.always != true,
                        startParams = timer.startParams?.let {
                            val params = it.map { entry ->
                                mapOf(
                                    "key" to entry.key,
                                    "value" to entry.value
                                )
                            }
                            JsonUtil.toJson(params, false)
                        },
                        // nodes 仅创作流通道生效：有值即指定创作节点，否则枚举创作环境全部节点；
                        // 非创作流通道忽略该关键字
                        nodeType = when {
                            yamlInput.channelCode != ChannelCode.CREATIVE_STREAM -> null
                            !timer.nodes.isNullOrEmpty() -> TimerNodeType.NODE_LIST
                            else -> TimerNodeType.ENV_ALL
                        },
                        // yaml 中存的是 workspaceName，转换为 Model 侧的 agentHashId
                        nodes = timer.nodes?.takeIf {
                            yamlInput.channelCode == ChannelCode.CREATIVE_STREAM
                        }?.mapNotNull { workspaceName ->
                            transferCache.getAgentHashIdByWorkspace(
                                userId = yamlInput.userId,
                                projectId = yamlInput.projectCode,
                                workspaceName = workspaceName
                            )
                        },
                        version = if (timer.newExpression.filterNonEmpty().isEmpty() &&
                                (timer.advanceExpression?.size ?: 0) == 1
                        ) {
                            // 2.*仅支持一个触发规则, 且没有newExpression入参
                            "2.*"
                        } else {
                            // 1.* 插件支持支持多个触发规则
                            "1.*"
                        }
                    ).checkTriggerElementEnable(timer.enable)
                )
            }
        }

        triggerOn.remote?.let { remote ->
            elementQueue.add(
                RemoteTriggerElement(
                    stepId = remote.id,
                    name = remote.name ?: "远程触发",
                    remoteToken = yamlInput.pipelineInfo?.pipelineId?.let {
                        transferCache.getPipelineRemoteToken(
                            userId = yamlInput.userId,
                            projectId = yamlInput.projectCode,
                            pipelineId = it
                        )
                    } ?: ""
                ).checkTriggerElementEnable(remote.enable == EnableType.TRUE.value)
            )
        }
    }

    /**
     * 将 `on:` 条目中的 TAPD 触发转换为对应 [TapdWebHookTriggerElement]。
     *
     * 与代码库触发的 `yaml2TriggerGit` 平级：一个 [TriggerOn] 承载一个 workspace 的
     * story / bug 配置（通过 `type: tapd` 区分）；story / bug 各自最多生成一个触发元素。
     */
    fun yaml2TriggerTapd(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val workspaceId = triggerOn.workspaceId ?: return
        triggerOn.story?.let { story ->
            elementQueue.add(
                buildTapdElement(
                    workspaceId = workspaceId,
                    eventType = TapdEventType.STORY,
                    rule = story
                )
            )
        }
        triggerOn.bug?.let { bug ->
            elementQueue.add(
                buildTapdElement(
                    workspaceId = workspaceId,
                    eventType = TapdEventType.BUG,
                    rule = bug
                )
            )
        }
    }

    private fun buildTapdElement(
        workspaceId: String,
        eventType: TapdEventType,
        rule: TapdRule
    ): TapdWebHookTriggerElement {
        val includeStoryAction = rule.action?.takeIf { eventType == TapdEventType.STORY }
        val includeBugAction = rule.action?.takeIf { eventType == TapdEventType.BUG }
        return TapdWebHookTriggerElement(
            name = rule.name ?: "TAPD事件触发",
            stepId = rule.id,
            data = TapdWebHookTriggerData(
                input = TapdWebHookTriggerInput(
                    workspaceId = workspaceId,
                    eventType = eventType,
                    includeStoryAction = includeStoryAction,
                    includeBugAction = includeBugAction,
                    includeUsers = rule.users,
                    excludeUsers = rule.usersIgnore,
                    includeLabels = rule.labels?.join(),
                    excludeLabels = rule.labelsIgnore?.join(),
                    includePriority = rule.priorities?.join(),
                    includeStatuses = rule.states?.join(),
                    excludeStatuses = rule.statesIgnore?.join(),
                    includeOwner = rule.owners,
                    excludeOwner = rule.ownersIgnore
                )
            )
        ).checkTriggerElementEnable(rule.enable) as TapdWebHookTriggerElement
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerGitlab(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val repositoryType = if (triggerOn.repoName.isNullOrBlank()) {
            TriggerRepositoryType.SELF
        } else {
            TriggerRepositoryType.NAME
        }
        triggerOn.push?.let { push ->
            elementQueue.add(
                CodeGitlabWebHookTriggerElement(
                    stepId = push.id,
                    name = push.name ?: "Gitlab事件触发",
                    branchName = push.branches.nonEmptyOrNull()?.join(),
                    excludeBranchName = push.branchesIgnore.nonEmptyOrNull()?.join(),
                    includePaths = push.paths.nonEmptyOrNull()?.join(),
                    excludePaths = push.pathsIgnore.nonEmptyOrNull()?.join(),
                    includeUsers = push.users,
                    excludeUsers = push.usersIgnore,
                    pathFilterType = push.pathFilterType?.let { PathFilterType.valueOf(it) }
                        ?: PathFilterType.NamePrefixFilter,
                    eventType = CodeEventType.PUSH,
                    includeMrAction = push.action ?: listOf(
                        TGitPushActionType.PUSH_FILE.value,
                        TGitPushActionType.NEW_BRANCH.value
                    ),
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(push.enable).apply {
                    version = "1.*"
                }
            )
        }

        triggerOn.tag?.let { tag ->
            elementQueue.add(
                CodeGitlabWebHookTriggerElement(
                    stepId = tag.id,
                    name = tag.name ?: "Gitlab变更触发",
                    tagName = tag.tags.nonEmptyOrNull()?.join(),
                    excludeTagName = tag.tagsIgnore.nonEmptyOrNull()?.join(),
                    includeUsers = tag.users,
                    excludeUsers = tag.usersIgnore,
                    eventType = CodeEventType.TAG_PUSH,
                    repositoryType = repositoryType,
                    repositoryName = triggerOn.repoName
                ).checkTriggerElementEnable(tag.enable).apply {
                    version = "1.*"
                }
            )
        }

        triggerOn.mr?.let { mr ->
            elementQueue.add(
                convertGitlabTriggerElement(mr, false, repositoryType, triggerOn.repoName)
            )
        }

        triggerOn.mrMerged?.let { mr ->
            elementQueue.add(
                convertGitlabTriggerElement(mr, true, repositoryType, triggerOn.repoName)
            )
        }
    }

    private fun getScmTriggerAtomCode(scmCode: String?): String? {
        // 旧版 YAML 转换用 SCM_GIT 作为未指定代码源时的占位值。
        if (scmCode.isNullOrBlank() || scmCode == ScmType.SCM_GIT.name) return null
        return "code${scmCode.replaceFirstChar { it.uppercase() }}WebHookTrigger"
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerScmGit(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val atomCode = getScmTriggerAtomCode(triggerOn.scmCode)
        val repositoryType = if (triggerOn.repoName.isNullOrBlank()) {
            TriggerRepositoryType.SELF
        } else {
            TriggerRepositoryType.NAME
        }
        triggerOn.push?.let { push ->
            elementQueue.add(
                CodeScmGitWebHookTriggerElement(
                    stepId = push.id,
                    atomCode = atomCode,
                    name = push.name ?: "Git通用事件触发",
                    data = CodeScmGitWebHookTriggerData(
                        input = CodeScmGitWebHookTriggerInput(
                            branchName = push.branches.nonEmptyOrNull()?.join(),
                            excludeBranchName = push.branchesIgnore.nonEmptyOrNull()?.join(),
                            includePaths = push.paths.nonEmptyOrNull()?.join(),
                            excludePaths = push.pathsIgnore.nonEmptyOrNull()?.join(),
                            includeUsers = push.users?.joinToString(separator = ","),
                            excludeUsers = push.usersIgnore?.joinToString(separator = ","),
                            pathFilterType = push.pathFilterType?.let { PathFilterType.valueOf(it) }
                                ?: PathFilterType.NamePrefixFilter,
                            eventType = CodeEventType.PUSH,
                            actions = push.action ?: listOf(
                                EventAction.PUSH_FILE.value,
                                EventAction.NEW_BRANCH.value
                            ),
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName,
                            scmCode = triggerOn.scmCode ?: ScmType.SCM_GIT.name
                        )
                    )
                ).checkTriggerElementEnable(push.enable).apply {
                    version = "1.*"
                }
            )
        }

        triggerOn.mr?.let { mr ->
            elementQueue.add(
                CodeScmGitWebHookTriggerElement(
                    stepId = mr.id,
                    atomCode = atomCode,
                    name = mr.name ?: "Git通用事件触发",
                    data = CodeScmGitWebHookTriggerData(
                        input = CodeScmGitWebHookTriggerInput(
                            branchName = mr.targetBranches.nonEmptyOrNull()?.join(),
                            excludeBranchName = mr.targetBranchesIgnore.nonEmptyOrNull()?.join(),
                            includeSourceBranchName = mr.sourceBranches.nonEmptyOrNull()?.join(),
                            excludeSourceBranchName = mr.sourceBranchesIgnore.nonEmptyOrNull()?.join(),
                            includePaths = mr.paths.nonEmptyOrNull()?.join(),
                            excludePaths = mr.pathsIgnore.nonEmptyOrNull()?.join(),
                            includeUsers = mr.users?.joinToString(separator = ","),
                            excludeUsers = mr.usersIgnore?.joinToString(separator = ","),
                            block = mr.blockMr,
                            enableCheck = mr.reportCommitCheck,
                            pathFilterType = mr.pathFilterType?.let { PathFilterType.valueOf(it) }
                                ?: PathFilterType.NamePrefixFilter,
                            actions = mr.action ?: listOf(
                                EventAction.OPEN.value,
                                EventAction.REOPEN.value,
                                EventAction.PUSH_UPDATE.value
                            ),
                            eventType = CodeEventType.MERGE_REQUEST,
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName,
                            scmCode = triggerOn.scmCode ?: ScmType.SCM_GIT.name
                        )
                    )
                ).checkTriggerElementEnable(mr.enable).apply {
                    version = "1.*"
                }
            )
        }
    }

    @Suppress("ComplexMethod")
    fun yaml2TriggerScmSvn(triggerOn: TriggerOn, elementQueue: MutableList<Element>) {
        val repositoryType = if (triggerOn.repoName.isNullOrBlank()) {
            TriggerRepositoryType.SELF
        } else {
            TriggerRepositoryType.NAME
        }
        triggerOn.push?.let { push ->
            elementQueue.add(
                CodeScmSvnWebHookTriggerElement(
                    stepId = push.id,
                    atomCode = getScmTriggerAtomCode(triggerOn.scmCode),
                    name = push.name ?: "SVN通用事件触发",
                    data = CodeScmSvnWebHookTriggerData(
                        input = CodeScmSvnWebHookTriggerInput(
                            scmCode = triggerOn.scmCode,
                            relativePath = push.paths.nonEmptyOrNull()?.join(),
                            excludePaths = push.pathsIgnore.nonEmptyOrNull()?.join(),
                            includeUsers = push.users?.joinToString(separator = ","),
                            excludeUsers = push.usersIgnore?.joinToString(separator = ","),
                            pathFilterType = push.pathFilterType?.let { PathFilterType.valueOf(it) }
                                ?: PathFilterType.NamePrefixFilter,
                            // todo action
                            repositoryType = repositoryType,
                            repositoryName = triggerOn.repoName
                        )
                    )
                ).checkTriggerElementEnable(push.enable)
            )
        }
    }

    private fun Element.checkTriggerElementEnable(enabled: Boolean?): Element {
        if (additionalOptions == null) {
            additionalOptions = ElementAdditionalOptions(runCondition = RunCondition.PRE_TASK_SUCCESS)
        }
        additionalOptions!!.enable = enabled ?: true
        return this
    }

    private fun List<String>.join() = this.joinToString(separator = ",")

    private fun String.disjoin() = this.split(",").filter { it.isNotBlank() }.ifEmpty { null }

    private fun List<String>?.nonEmptyOrNull() = this?.ifEmpty { null }

    private fun List<String>?.filterNonEmpty() = this?.filter { it.isNotBlank() } ?: listOf()

    private fun buildP4TriggerElement(
        rule: PushRule?,
        eventType: CodeEventType,
        repositoryType: TriggerRepositoryType,
        repoName: String?
    ): Element? {
        return rule?.let {
            CodeP4WebHookTriggerElement(
                stepId = rule.id,
                name = rule.name ?: "P4事件触发",
                data = CodeP4WebHookTriggerData(
                    input = CodeP4WebHookTriggerInput(
                        includePaths = rule.paths.nonEmptyOrNull()?.join(),
                        excludePaths = rule.pathsIgnore.nonEmptyOrNull()?.join(),
                        eventType = eventType,
                        repositoryType = repositoryType,
                        repositoryName = repoName
                    )
                )
            ).checkTriggerElementEnable(rule.enable).apply {
                // P4触发器(v2)仅支持CHANGE_COMMIT事件
                version = if (eventType == CodeEventType.CHANGE_COMMIT) "2.*" else "1.*"
            }
        }
    }

    fun buildP4TriggerOn(codeEventType: CodeEventType?, triggerOn: TriggerOn, rule: PushRule) {
        when (codeEventType) {
            CodeEventType.CHANGE_COMMIT -> triggerOn.changeCommit = rule
            CodeEventType.CHANGE_SUBMIT -> triggerOn.changeSubmit = rule
            CodeEventType.CHANGE_CONTENT -> triggerOn.changeContent = rule
            CodeEventType.SHELVE_COMMIT -> triggerOn.shelveCommit = rule
            CodeEventType.SHELVE_SUBMIT -> triggerOn.shelveSubmit = rule
            else -> {}
        }
    }

    private fun convertGitTriggerElement(
        mr: MrRule,
        merged: Boolean,
        repositoryType: TriggerRepositoryType,
        repoName: String?
    ): Element {
        val (includeMrAction, eventType, elementVersion) = if (merged) {
            // MR_ACC 事件使用1.*版本
            Triple(null, CodeEventType.MERGE_REQUEST_ACCEPT, "1.*")
        } else {
            // 其他场景默认使用2.*版本
            val actions = mr.action ?: listOf(
                TGitMrEventAction.OPEN.value,
                TGitMrEventAction.REOPEN.value,
                TGitMrEventAction.PUSH_UPDATE.value
            )
            Triple(actions, CodeEventType.MERGE_REQUEST, "2.*")
        }
        return CodeGitWebHookTriggerElement(
            stepId = mr.id,
            name = mr.name ?: "Git事件触发",
            branchName = mr.targetBranches.nonEmptyOrNull()?.join(),
            excludeBranchName = mr.targetBranchesIgnore.nonEmptyOrNull()?.join(),
            includeSourceBranchName = mr.sourceBranches.nonEmptyOrNull()?.join(),
            excludeSourceBranchName = mr.sourceBranchesIgnore.nonEmptyOrNull()?.join(),
            includePaths = mr.paths.nonEmptyOrNull()?.join(),
            excludePaths = mr.pathsIgnore.nonEmptyOrNull()?.join(),
            includeUsers = mr.users,
            excludeUsers = mr.usersIgnore,
            block = mr.blockMr,
            webhookQueue = mr.webhookQueue,
            enableCheck = mr.reportCommitCheck,
            enableQualityReport = mr.reportQualityResults,
            pathFilterType = mr.pathFilterType?.let { PathFilterType.valueOf(it) }
                ?: PathFilterType.NamePrefixFilter,
            includeMrAction = includeMrAction,
            eventType = eventType,
            repositoryType = repositoryType,
            repositoryName = repoName,
            enableThirdFilter = !mr.custom?.url.isNullOrBlank(),
            thirdUrl = mr.custom?.url,
            thirdSecretToken = mr.custom?.credentials,
            skipWip = mr.skipWip,
            includeLabels = mr.labels.nonEmptyOrNull()?.join(),
            excludeLabels = mr.labelsIgnore.nonEmptyOrNull()?.join()
        ).checkTriggerElementEnable(mr.enable).apply {
            version = elementVersion
        }
    }

    private fun convertTGitTriggerElement(
        mr: MrRule,
        merged: Boolean,
        repositoryType: TriggerRepositoryType,
        repoName: String?
    ): Element {
        val (includeMrAction, eventType, elementVersion) = if (merged) {
            // MR_ACC 事件使用1.*版本
            Triple(null, CodeEventType.MERGE_REQUEST_ACCEPT, "1.*")
        } else {
            // 其他场景默认使用2.*版本
            val actions = mr.action ?: listOf(
                TGitMrEventAction.OPEN.value,
                TGitMrEventAction.REOPEN.value,
                TGitMrEventAction.PUSH_UPDATE.value
            )
            Triple(actions, CodeEventType.MERGE_REQUEST, "2.*")
        }
        return CodeTGitWebHookTriggerElement(
            stepId = mr.id,
            name = mr.name ?: "TGit事件触发",
            data = CodeTGitWebHookTriggerData(
                input = CodeTGitWebHookTriggerInput(
                    branchName = mr.targetBranches.nonEmptyOrNull()?.join(),
                    excludeBranchName = mr.targetBranchesIgnore.nonEmptyOrNull()?.join(),
                    includeSourceBranchName = mr.sourceBranches.nonEmptyOrNull()?.join(),
                    excludeSourceBranchName = mr.sourceBranchesIgnore.nonEmptyOrNull()?.join(),
                    includePaths = mr.paths.nonEmptyOrNull()?.join(),
                    excludePaths = mr.pathsIgnore.nonEmptyOrNull()?.join(),
                    includeUsers = mr.users,
                    excludeUsers = mr.usersIgnore,
                    block = mr.blockMr,
                    webhookQueue = mr.webhookQueue,
                    enableCheck = mr.reportCommitCheck,
                    enableQualityReport = mr.reportQualityResults,
                    pathFilterType = mr.pathFilterType?.let { PathFilterType.valueOf(it) }
                        ?: PathFilterType.NamePrefixFilter,
                    includeMrAction = includeMrAction,
                    eventType = eventType,
                    repositoryType = repositoryType,
                    repositoryName = repoName,
                    skipWip = mr.skipWip,
                    includeLabels = mr.labels.nonEmptyOrNull()?.join(),
                    excludeLabels = mr.labelsIgnore.nonEmptyOrNull()?.join()
                )
            )
        ).checkTriggerElementEnable(mr.enable).apply {
            version = elementVersion
        }
    }

    private fun convertGitlabTriggerElement(
        mr: MrRule,
        merged: Boolean,
        repositoryType: TriggerRepositoryType,
        repoName: String?
    ): Element {
        val (includeMrAction, eventType) = if (merged) {
            Pair(null, CodeEventType.MERGE_REQUEST_ACCEPT)
        } else {
            val actions = mr.action ?: listOf(
                TGitMrEventAction.OPEN.value,
                TGitMrEventAction.REOPEN.value,
                TGitMrEventAction.PUSH_UPDATE.value
            )
            Pair(actions, CodeEventType.MERGE_REQUEST)
        }
        return CodeGitlabWebHookTriggerElement(
            stepId = mr.id,
            name = mr.name ?: "Gitlab事件触发",
            branchName = mr.targetBranches.nonEmptyOrNull()?.join(),
            excludeBranchName = mr.targetBranchesIgnore.nonEmptyOrNull()?.join(),
            includeSourceBranchName = mr.sourceBranches.nonEmptyOrNull()?.join(),
            excludeSourceBranchName = mr.sourceBranchesIgnore.nonEmptyOrNull()?.join(),
            includePaths = mr.paths.nonEmptyOrNull()?.join(),
            excludePaths = mr.pathsIgnore.nonEmptyOrNull()?.join(),
            includeUsers = mr.users,
            excludeUsers = mr.usersIgnore,
            block = mr.blockMr,
            pathFilterType = mr.pathFilterType?.let { PathFilterType.valueOf(it) }
                ?: PathFilterType.NamePrefixFilter,
            includeMrAction = includeMrAction,
            eventType = eventType,
            repositoryType = repositoryType,
            repositoryName = repoName,
            includeLabels = mr.labels.nonEmptyOrNull()?.join(),
            excludeLabels = mr.labelsIgnore.nonEmptyOrNull()?.join()
        ).checkTriggerElementEnable(mr.enable).apply {
            version = "1.*"
        }
    }
}
