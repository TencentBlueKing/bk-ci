<!-- BEGIN MUNGE: GENERATED_TOC -->
- [v4.2.0-rc.4](#v420-rc4)
   - [Changelog since v4.2.0-rc.3](#changelog-since-v420-rc3)

- [v4.2.0-rc.3](#v420-rc3)
   - [Changelog since v4.2.0-rc.2](#changelog-since-v420-rc2)

- [v4.2.0-rc.2](#v420-rc2)
   - [Changelog since v4.2.0-rc.1](#changelog-since-v420-rc1)

- [v4.2.0-rc.1](#v420-rc1)
   - [Changelog since v4.1.0](#changelog-since-v410)

<!-- END MUNGE: GENERATED_TOC -->



<!-- NEW RELEASE NOTES ENTRY -->
# v4.2.0-rc.12
## 2026-12-28
### Changelog since v4.2.0-rc.10
### Summary
Key changes in this release:

**Features**
- The BK-CI AI Assistant and Creation Flow digital avatars are supported, and the AI Assistant supports hibernating/destroying inactive instances
- Pipeline code change records support AI-generated summaries
- Enhanced TAPD and Git event triggers: status settings, trigger variables, and bypassing path filtering based on a changed-line threshold
- Pipeline/Creation Flow notification timings now support build cancellation and version release
- Enhanced Environment Management: batch start/stop of nodes, batch copying of IPs, and specifying container CPU and memory limits
- Pipeline template editing supports copying system variables, and saving a pipeline checks for circular sub-pipeline dependencies
- Support displaying automated test results for artifacts

**Bug Fixes**
- Fixed the issue where an uncleared dispatch retry flag caused infinite retries
- Fixed the issue where the AES encryption key became an empty string after a containerized deployment upgrade, making existing credentials undecryptable
- Fixed the issue where editing a pipeline deleted pipeline-level callbacks registered via the API
- Fixed the issue where the repository sync status stayed "syncing" after enabling PAC

#### New Features

##### Pipeline
- [New] feat: Support obtaining a short link to pipeline build details via OpenAPI [Link](http://github.com/TencentBlueKing/bk-ci/issues/14084)
- [New] feat: Git event triggers support bypassing path filtering based on a changed-line threshold (≥1000 lines) [Link](http://github.com/TencentBlueKing/bk-ci/issues/14033)
- [New] feat: Add trigger variables to TAPD event triggers [Link](http://github.com/TencentBlueKing/bk-ci/issues/14080)
- [New] feat: Pipeline notifications add the "build cancelled" send timing [Link](http://github.com/TencentBlueKing/bk-ci/issues/11699)
- [New] feat: Pipeline template editing supports copying system variables [Link](http://github.com/TencentBlueKing/bk-ci/issues/13984)
- [New] feat: Add a manual review entry for stage success scenarios [Link](http://github.com/TencentBlueKing/bk-ci/issues/14026)
- [New] feat: TAPD triggers support status settings [Link](http://github.com/TencentBlueKing/bk-ci/issues/13898)
- [New] feat: Check for circular sub-pipeline dependencies when saving a pipeline [Link](http://github.com/TencentBlueKing/bk-ci/issues/10479)
- [New] feat: Pipeline code change records support AI-generated summaries [Link](http://github.com/TencentBlueKing/bk-ci/issues/11228)
- [New] feat: Support disabling/enabling PAC pipelines from the UI [Link](http://github.com/TencentBlueKing/bk-ci/issues/13505)
- [New] feat: Support displaying automated test results for artifacts [Link](http://github.com/TencentBlueKing/bk-ci/issues/11462)
- [New] feat: Docker jobs on private build machines can skip mounting the workspace [Link](http://github.com/TencentBlueKing/bk-ci/issues/13748)

##### Repository
- [New] feat: The repository address of an already associated repository can be changed in its existing configuration [Link](http://github.com/TencentBlueKing/bk-ci/issues/13130)
- [New] feat: Trigger events support querying by event source ID (commitId, mrId, etc.) [Link](http://github.com/TencentBlueKing/bk-ci/issues/12931)

##### Store
- [New] feat: The Store supports an OpenAPI interface for querying all installable applications [Link](http://github.com/TencentBlueKing/bk-ci/issues/14073)
- [New] Support displaying version logs in the Store [Link](http://github.com/TencentBlueKing/bk-ci/issues/1761)

##### Environment Management
- [New] feat: [Environment Management] Build environments support batch start/stop of nodes, and all environments support batch copying IPs [Link](http://github.com/TencentBlueKing/bk-ci/issues/13749)
- [New] feat: [Environment Management] Add version, concurrency, cores, and memory to the node list [Link](http://github.com/TencentBlueKing/bk-ci/issues/13747)
- [New] feat: Environment Management supports Creation Flow digital avatars [Link](http://github.com/TencentBlueKing/bk-ci/issues/13765)
- [New] feat: [Environment Management] Build environments and nodes support specifying container CPU and memory limits [Link](http://github.com/TencentBlueKing/bk-ci/issues/13759)

##### Permission Center
- [New] feat: Rectify the open interfaces of the auth service [Link](http://github.com/TencentBlueKing/bk-ci/issues/10403)

##### Others
- [New] feat: The BK-CI AI Assistant supports hibernating/destroying inactive instances [Link](http://github.com/TencentBlueKing/bk-ci/issues/14097)
- [New] bug: The repository branch/Tag list API conflicts with the v4_repository_get gateway route [Link](http://github.com/TencentBlueKing/bk-ci/issues/13992)
- [New] feat: The BK-CI AI Assistant supports new features [Link](http://github.com/TencentBlueKing/bk-ci/issues/13955)
- [New] feat: Creation Flow supports digital avatars [Link](http://github.com/TencentBlueKing/bk-ci/issues/13770)
- [New] feat: Creation Flow supports digital avatars [Link](http://github.com/TencentBlueKing/bk-ci/issues/13702)
- [New] api: Identify resources depended on by skills and MCP separately [Link](http://github.com/TencentBlueKing/bk-ci/issues/13964)
- [New] feat: Optimize dispatch performance [Link](http://github.com/TencentBlueKing/bk-ci/issues/13925)
- [New] feat: Upgrade the open-source JDK image [Link](http://github.com/TencentBlueKing/bk-ci/issues/13957)
- [New] Optimize the pipeline log tab [Link]()
- [New] feat: Add parameters such as node_ip for manual Creation Flow trigger scenarios [Link](http://github.com/TencentBlueKing/bk-ci/issues/13927)
- [New] feat: Add an interface for obtaining the Gongfeng collaboration edition OAuth token during builds [Link](http://github.com/TencentBlueKing/bk-ci/issues/13907)
- [New] feat: Support the BK-CI AI Assistant [Link](http://github.com/TencentBlueKing/bk-ci/issues/12737)
- [New] feat: Add sensitive operation prompts during permission grants [Link](http://github.com/TencentBlueKing/bk-ci/issues/13863)
- [New] feat: Pipeline/Creation Flow notification timings support cancellation and version release [Link](http://github.com/TencentBlueKing/bk-ci/issues/13489)

#### Improvements

##### Pipeline
- [Improved] pref: Optimize the logic for retrieving cancelled plugin task IDs during Job heartbeats [Link](http://github.com/TencentBlueKing/bk-ci/issues/13948)
- [Improved] perf: Optimize log background colors and loading stutter [Link](http://github.com/TencentBlueKing/bk-ci/issues/14054)
- [Improved] perf: Optimize SCM webhook parsing and the enhancement flow to reduce cross-service traffic and invalid trigger events [Link](http://github.com/TencentBlueKing/bk-ci/issues/13998)
- [Improved] perf: Optimize the issue where referencing the settings context under the env keyword does not take effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/12281)
- [Improved] perf: Split process error codes by domain to reduce merge conflicts and number collisions [Link](http://github.com/TencentBlueKing/bk-ci/issues/13930)
- [Improved] perf: Support pipeline variables larger than 4K [Link](http://github.com/TencentBlueKing/bk-ci/issues/12636)
- [Improved] perf: Scheduled triggers do not send failure notifications when the project is disabled, the pipeline is disabled, or the code is unchanged [Link](http://github.com/TencentBlueKing/bk-ci/issues/14035)
- [Improved] perf: Separate webhook and scheduled triggers from Process [Link](http://github.com/TencentBlueKing/bk-ci/issues/13582)
- [Improved] perf: Improve the wording for unmatched trigger events [Link](http://github.com/TencentBlueKing/bk-ci/issues/13471)
- [Improved] feat: After retrying a failed task in a sub-pipeline, the parent pipeline status changes to RUNNING [Link](http://github.com/TencentBlueKing/bk-ci/issues/8609)
- [Improved] perf: Refactor the trigger service package structure [Link](http://github.com/TencentBlueKing/bk-ci/issues/13832)
- [Improved] perf: Remove cds trigger-related code [Link](http://github.com/TencentBlueKing/bk-ci/issues/13696)
- [Improved] perf: Make the lightweight build history model data mapping code compatible with older Kotlin versions [Link](http://github.com/TencentBlueKing/bk-ci/issues/12671)

##### Repository
- [Improved] perf: Optimize the display of group component descriptions [Link](http://github.com/TencentBlueKing/bk-ci/issues/14082)

##### Environment Management
- [Improved] perf: Optimize the display of build task statistics [Link](http://github.com/TencentBlueKing/bk-ci/issues/13972)

##### Log Service
- [Improved] feat: Optimize the pipeline log tab [Link](http://github.com/TencentBlueKing/bk-ci/issues/13576)

##### Permission Center
- [Improved] perf: Optimize project service query/create/edit operations [Link](http://github.com/TencentBlueKing/bk-ci/issues/14031)

##### Agent
- [Improved] docs: Incorporate frontend AGENTS.md and code style guidelines, and clean up conflicting build and check configurations [Link](http://github.com/TencentBlueKing/bk-ci/issues/13598)

##### Others
- [Improved] perf: Support copying a pipeline as a draft, to be published after the user finishes editing [Link](http://github.com/TencentBlueKing/bk-ci/issues/13036)
- [Improved] perf: [PAC] After YAML pipeline version generation fails, subsequent triggers only report "branch version does not exist", leaving users unable to learn the failure reason [Link](http://github.com/TencentBlueKing/bk-ci/issues/13971)
- [Improved] feat: Add security guideline reminders [Link](http://github.com/TencentBlueKing/bk-ci/issues/13905)
- [Improved] pref: Optimize the Permission Center search [Link](http://github.com/TencentBlueKing/bk-ci/issues/13931)
- [Improved] feat: Allow finding the corresponding commit record by buildID [Link](http://github.com/TencentBlueKing/bk-ci/issues/6305)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: The log conclusion bar of a failed Job should not show the number of skipped steps at the same time [Link](http://github.com/TencentBlueKing/bk-ci/issues/13991)
- [Fixed] bug: When a sub-pipeline call plugin passes a checkbox-type parameter variable to the sub-pipeline, the variable cannot be configured manually [Link](http://github.com/TencentBlueKing/bk-ci/issues/14079)
- [Fixed] bug: Fix data issues such as duration for the second retry run after a pipeline was cancelled in certain scenarios [Link](http://github.com/TencentBlueKing/bk-ci/issues/14028)
- [Fixed] bugfix: An uncleared dispatch retry flag causes infinite retries [Link](http://github.com/TencentBlueKing/bk-ci/issues/14070)
- [Fixed] bug: Updating template orchestration via OpenAPI resets template basic settings (labels, concurrency settings, etc.) [Link](http://github.com/TencentBlueKing/bk-ci/issues/14011)
- [Fixed] bug: Step output variables are not replaced in the manual review plugin's review dialog [Link](http://github.com/TencentBlueKing/bk-ci/issues/14042)
- [Fixed] bug: [PAC] After enabling PAC, the synced file list is not persisted, causing an abnormal repository sync status (always syncing) [Link](http://github.com/TencentBlueKing/bk-ci/issues/14040)
- [Fixed] bug: TAPD trigger event descriptions lack backend i18n configuration [Link](http://github.com/TencentBlueKing/bk-ci/issues/14038)
- [Fixed] bug: When editing a template and adding a scheduled trigger with multi-select type inputs, optimize the display of UI input values and the values after upgrading instances [Link](http://github.com/TencentBlueKing/bk-ci/issues/14017)
- [Fixed] bug: The GitHub issue trigger assignee filter only takes effect when the assignee field has a value [Link](http://github.com/TencentBlueKing/bk-ci/issues/13942)
- [Fixed] feat: Stage and plugin reviews support WeCom card buttons [Link](http://github.com/TencentBlueKing/bk-ci/issues/13390)
- [Fixed] bug: The variable ${{ci.tapd_title}} is empty when the TAPD status changes [Link](http://github.com/TencentBlueKing/bk-ci/issues/13899)
- [Fixed] feat: GitHub event triggers support the "include the following people" configuration [Link](http://github.com/TencentBlueKing/bk-ci/issues/13939)
- [Fixed] bug: Editing a pipeline deletes pipeline-level callbacks registered via the API [Link](http://github.com/TencentBlueKing/bk-ci/issues/13912)
- [Fixed] bug: Updating an instance should not refresh the pipeline orchestration when the template version name is the same [Link](http://github.com/TencentBlueKing/bk-ci/issues/13449)
- [Fixed] bug: Saving T_PIPELINE_SETTING reports "Deadlock found when trying to get lock; try restarting transaction" [Link](http://github.com/TencentBlueKing/bk-ci/issues/13570)
- [Fixed] bug: Issue with the project list sorting [Link](http://github.com/TencentBlueKing/bk-ci/issues/13729)
- [Fixed] bug: Fix the pipeline template update instantiation failure [Link](http://github.com/TencentBlueKing/bk-ci/issues/13773)

##### Repository
- [Fixed] bug: TGit repositories do not set a Webhook Secret when enabling PAC, causing callback verification failures [Link](http://github.com/TencentBlueKing/bk-ci/issues/14093)
- [Fixed] bug: Repeated decoding when querying a repository by alias causes special character parsing errors [Link](http://github.com/TencentBlueKing/bk-ci/issues/13871)
- [Fixed] bug: Authorization data is not displayed when opening TGit after resetting Gongfeng authorization first [Link](http://github.com/TencentBlueKing/bk-ci/issues/14059)
- [Fixed] bug: The listEventDetail API returns 400 when the reason of a repository trigger event detail is undefined [Link](http://github.com/TencentBlueKing/bk-ci/issues/14057)
- [Fixed] bug: When associating a repository via OAuth, the authorized account is written as a BK-CI user, so the authorization identity cannot be found [Link](http://github.com/TencentBlueKing/bk-ci/issues/14048)
- [Fixed] bug: Non-OAuth repositories are automatically switched to OAuth when enabling PAC, causing the URL to be modified and OAuth identity privilege escalation [Link](http://github.com/TencentBlueKing/bk-ci/issues/14045)
- [Fixed] fix: Query issues when switching result categories for repository event trigger results [Link](http://github.com/TencentBlueKing/bk-ci/issues/13977)

##### Store
- [Fixed] bug: Querying the installed version of a project component may report an error or return an old version [Link](http://github.com/TencentBlueKing/bk-ci/issues/13880)
- [Fixed] bug: A null pointer occurs in the publishing flow when the Store version release record is missing [Link](http://github.com/TencentBlueKing/bk-ci/issues/13920)

##### Credential Management
- [Fixed] bug: After a containerized deployment upgrade, the AES encryption key becomes an empty string and existing credentials and other encrypted data cannot be decrypted [Link](http://github.com/TencentBlueKing/bk-ci/issues/14015)

##### Permission Center
- [Fixed] bug: After disabling and re-enabling permission management for a pipeline group, the default user group is not created and the permission roles page keeps loading [Link](http://github.com/TencentBlueKing/bk-ci/issues/14006)

##### Project Management
- [Fixed] perf: Optimize the set/export environment variable logic in scripts [Link](http://github.com/TencentBlueKing/bk-ci/issues/13124)
- [Fixed] feat: Support personal projects [Link](http://github.com/TencentBlueKing/bk-ci/issues/12852)

##### Others
- [Fixed] bug: Archive deletion uses the archive data source to clean up public variable references by mistake [Link](http://github.com/TencentBlueKing/bk-ci/issues/13923)
- [Fixed] fix: The artifactory local disk mode lacks parameter validation [Link](http://github.com/TencentBlueKing/bk-ci/issues/14001)
- [Fixed] bug: A plugin applicable to both creation and cloud task environments cannot be used in cloud task environments [Link](http://github.com/TencentBlueKing/bk-ci/issues/13995)
- [Fixed] bug: [OpenAPI] v4_user_pipeline_lock fails to enable a pipeline: when enable=true the request body is null, returning "Body parameter 4 was null" [Link](http://github.com/TencentBlueKing/bk-ci/issues/13963)
- [Fixed] bug: When the latest pipeline version is not in the first 15 entries, clicking switch to the latest version does not work [Link](http://github.com/TencentBlueKing/bk-ci/issues/13674)
- [Fixed] bug: Creation Flow scheduled triggers can only be triggered in the Creation Flow cluster [Link](http://github.com/TencentBlueKing/bk-ci/issues/13934)
- [Fixed] bugfix: Environment Management start/stop is overwritten, so dynamic environments cannot be started/stopped [Link](http://github.com/TencentBlueKing/bk-ci/issues/13398)
- [Fixed] bug: Plugin-associated pipeline queries fail when ONLY_FULL_GROUP_BY is enabled [Link](http://github.com/TencentBlueKing/bk-ci/issues/13877)
- [Fixed] bug: Clicking remove in Store template management has no response [Link](http://github.com/TencentBlueKing/bk-ci/issues/13826)
- [Fixed] bug: After pipeline template initialization fails, a no-permission error is shown incorrectly and the page does not return to the list [Link](http://github.com/TencentBlueKing/bk-ci/issues/13824)
- [Fixed] bug: Templates are displayed repeatedly after searching on the pipeline template installation page [Link](http://github.com/TencentBlueKing/bk-ci/issues/13822)
- [Fixed] bug: PAC files are still shown as clickable links when no access address is available [Link](http://github.com/TencentBlueKing/bk-ci/issues/13820)
- [Fixed] bug: Pipeline template type filtering uses enum display values, so the corresponding type cannot be found [Link](http://github.com/TencentBlueKing/bk-ci/issues/13811)
- [Fixed] bug: Concurrency policies and queue parameters are not fully inherited when cloning a pipeline template [Link](http://github.com/TencentBlueKing/bk-ci/issues/13812)

# v4.2.0-rc.10
## 2026-11-24
### Changelog since v4.2.0-rc.9
### Summary
Key changes in this release:

**Features**
- Build detail pages show start and end times for each stage, making it easier to review stage durations
- The Store supports storing, reading, and selection retrieval of plugin runtime contracts, making it easier for AI to obtain plugin capabilities
- Triggers support artifact arrival events, so pipelines can be triggered when artifacts are stored
- PAC pipelines can be disabled/enabled from the UI
- Script plugins can report error codes and error messages
- Creation Flow supports digital avatar nodes
- Sensitive permission user groups add risk reminder confirmations, and permission grants add sensitive operation prompts

**Bug Fixes**
- Fixed the issue where a dependent Job id specified via a variable did not take effect
- Fixed the occasional "Lock wait timeout" when clearing trigger subscriptions during PAC pipeline publishing
- Fixed the issue where the build detail page did not auto-refresh to show artifact quality after a pipeline finished, requiring a manual refresh

#### New Features

##### Pipeline
- [New] feat: Build detail pages show start and end times for each stage [Link](http://github.com/TencentBlueKing/bk-ci/issues/13760)
- [New] feat: Stage and plugin reviews support WeCom card buttons [Link](http://github.com/TencentBlueKing/bk-ci/issues/13390)
- [New] feat: Support disabling/enabling PAC pipelines from the UI [Link](http://github.com/TencentBlueKing/bk-ci/issues/13505)
- [New] feat: Triggers support artifact arrival events [Link](http://github.com/TencentBlueKing/bk-ci/issues/13385)
- [New] feat: Script plugins support reporting error codes and error messages [Link](http://github.com/TencentBlueKing/bk-ci/issues/13305)
- [New] feat: Pipeline concurrency queue supports a handling strategy when new tasks arrive [Link](http://github.com/TencentBlueKing/bk-ci/issues/12840)

##### Project Management
- [New] feat: Add risk reminder confirmations to sensitive permission user groups [Link](http://github.com/TencentBlueKing/bk-ci/issues/13900)

##### Others
- [New] feat: Optimize dispatch performance [Link](http://github.com/TencentBlueKing/bk-ci/issues/13925)
- [New] feat: Creation Flow supports digital avatars [Link](http://github.com/TencentBlueKing/bk-ci/issues/13770)
- [New] feat: Add sensitive operation prompts during permission grants [Link](http://github.com/TencentBlueKing/bk-ci/issues/13863)
- [New] Close the service/op interfaces [Link](http://github.com/TencentBlueKing/bk-ci/issues/13843)

#### Improvements

##### Pipeline
- [Improved] perf: Remove cds trigger-related code [Link](http://github.com/TencentBlueKing/bk-ci/issues/13696)
- [Improved] perf: Improve the poor readability of scripts saved via the pipeline UI after conversion to YAML [Link](http://github.com/TencentBlueKing/bk-ci/issues/13070)

##### Others
- [Improved] feat: Support AI in obtaining plugin runtime contracts: storage, reading, and selection retrieval [Link](http://github.com/TencentBlueKing/bk-ci/issues/13884)
- [Improved] pref: Optimize the display of cancellation logic on the build detail page [Link](http://github.com/TencentBlueKing/bk-ci/issues/13837)
- [Improved] perf: Optimize Creation Flow message notifications [Link](http://github.com/TencentBlueKing/bk-ci/issues/13800)

#### Bug Fixes

##### Pipeline
- [Fixed] perf: Optimize the issue where overly long review descriptions are obscured [Link](http://github.com/TencentBlueKing/bk-ci/issues/13828)
- [Fixed] fix: Fix the issue where a dependent Job id specified via a variable does not take effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/11022)
- [Fixed] bug: After a pipeline finishes, the detail page does not auto-refresh to show artifact quality and requires a manual refresh [Link](http://github.com/TencentBlueKing/bk-ci/issues/13766)

##### Others
- [Fixed] bug: Occasional Lock wait timeout when clearing trigger subscriptions during PAC pipeline publishing [Link](http://github.com/TencentBlueKing/bk-ci/issues/13910)
- [Fixed] bugfix: Optimize dispatch slow queries [Link](http://github.com/TencentBlueKing/bk-ci/issues/13894)
- [Fixed] feat: The matrix job max concurrency supports variable placeholders [Link](http://github.com/TencentBlueKing/bk-ci/issues/13737)

# v4.2.0-rc.9
## 2026-11-05
### Changelog since v4.2.0-rc.8
### Summary
Key changes in this release:

**Features**
- Enhanced pipeline concurrency: raised the hard limit on the concurrency upper bound, added a handling strategy for newly arriving tasks in the concurrency queue, and enabled variable placeholders for the matrix job max concurrency
- Added cause-and-effect summaries to the build detail page and running-state status for easier build traceability
- Enhanced PAC: non-default branches can register scheduled triggers by their own branch YAML, and the Gongfeng collaboration edition supports PAC
- Stage and plugin reviews support WeCom card buttons
- Enhanced Environment Management: searching nodes supports batch IPs, importing build machines supports specifying concurrency and labels, a node task detail view is added, and the third-party build machine scheduling lock is optimized
- Added backend management capability for the AI module
- The Git event trigger plugin adds a switch to write back quality gate reports
- Personal projects are automatically enabled when a user logs in

**Bug Fixes**
- Fixed the issue where publishing a copied new instance would overwrite the original instance
- Fixed the pipeline template update instantiation failure
- Fixed the issue where clicking cancel when a job's plugin executes very fast could fail to cancel the job
- Fixed the issue where configuring log storage as lucene caused background errors when running pipelines and logs could not be found on the page

#### New Features

##### Pipeline
- [New] feat: Optimize the time calculation issue of some build detail pages [Link](http://github.com/TencentBlueKing/bk-ci/issues/11448)
- [New] bug: PAC YAML file deletion does not need to verify whether there is pipeline deletion permission [Link](http://github.com/TencentBlueKing/bk-ci/issues/13689)
- [New] feat: Raise the hard limit of the pipeline concurrency upper bound [Link](http://github.com/TencentBlueKing/bk-ci/issues/13731)
- [New] feat: Stage and plugin reviews support WeCom card buttons [Link](http://github.com/TencentBlueKing/bk-ci/issues/13390)
- [New] feat: [PAC] Non-default branches can register scheduled triggers by their own branch YAML [Link](http://github.com/TencentBlueKing/bk-ci/issues/13742)
- [New] feat: Add cause-and-effect summary to the status of the build detail page [Link](http://github.com/TencentBlueKing/bk-ci/issues/13477)
- [New] feat: Clear invalid fields when switching options during UI to YAML conversion [Link](http://github.com/TencentBlueKing/bk-ci/issues/13698)
- [New] feat: Pipeline concurrency queue supports a handling strategy when new tasks arrive [Link](http://github.com/TencentBlueKing/bk-ci/issues/12840)
- [New] feat: Git event trigger plugin adds a switch to write back quality gate reports [Link](http://github.com/TencentBlueKing/bk-ci/issues/13682)
- [New] feat: Add cause-and-effect summary to the running-state build detail [Link](http://github.com/TencentBlueKing/bk-ci/issues/13559)
- [New] feat: Add cause-and-effect summary to the build detail page in non-end status [Link](http://github.com/TencentBlueKing/bk-ci/issues/13519)
- [New] feat: Support multi-line variable values when the bash plugin outputs variables [Link](http://github.com/TencentBlueKing/bk-ci/issues/12879)
- [New] feat: Add cause-and-effect summary to the status of the build detail page [Link](http://github.com/TencentBlueKing/bk-ci/issues/13457)

##### Repository
- [New] feat: Gongfeng collaboration edition supports PAC [Link](http://github.com/TencentBlueKing/bk-ci/issues/13315)

##### Store
- [New] feat: The store component list query interface adds an install type return field [Link](http://github.com/TencentBlueKing/bk-ci/issues/13781)

##### Environment Management
- [New] feat: Searching nodes supports batch IP input by users [Link](http://github.com/TencentBlueKing/bk-ci/issues/13343)
- [New] feat: Optimize the third-party build machine environment scheduling lock [Link](http://github.com/TencentBlueKing/bk-ci/issues/13743)
- [New] feat: Add a view to the node task detail in environment management [Link](http://github.com/TencentBlueKing/bk-ci/issues/13340)
- [New] feat: Support specifying concurrency and labels when importing build machines [Link](http://github.com/TencentBlueKing/bk-ci/issues/13550)

##### Project Management
- [New] feat: Automatically enable personal projects when a user logs in [Link](http://github.com/TencentBlueKing/bk-ci/issues/13762)

##### Others
- [New] feat: The matrix job max concurrency supports variable placeholders [Link](http://github.com/TencentBlueKing/bk-ci/issues/13737)
- [New] feat: Optimize the JDK image certificate for bk-ci [Link](http://github.com/TencentBlueKing/bk-ci/issues/13794)
- [New] feat: Multi-tenant subpath branch syncs the trunk [Link](http://github.com/TencentBlueKing/bk-ci/issues/13520)
- [New] feat: The APIGW pipeline template detail interface returns branch version data [Link](http://github.com/TencentBlueKing/bk-ci/issues/13728)
- [New] feat: Supplement the backend management capability of the AI module [Link](http://github.com/TencentBlueKing/bk-ci/issues/13535)

#### Improvements

##### Pipeline
- [Improved] perf: Optimize pipeline cancellation logic [Link](http://github.com/TencentBlueKing/bk-ci/issues/13433)

##### Environment Management
- [Improved] bug: Handle the case where there is no pipelineId when jumping to the environment management pipeline/Job/Creation Flow view detail [Link](http://github.com/TencentBlueKing/bk-ci/issues/13709)

##### Others
- [Improved] perf: Optimize the container restart scenario [Link](http://github.com/TencentBlueKing/bk-ci/issues/13732)
- [Improved] perf: Optimize data cleanup logic [Link](http://github.com/TencentBlueKing/bk-ci/issues/13786)
- [Improved] perf: Optimize Creation Flow details [Link](http://github.com/TencentBlueKing/bk-ci/issues/13755)
- [Improved] perf: Add an authorization URL to the interface that determines whether the user has completed Gongfeng OAuth [Link](http://github.com/TencentBlueKing/bk-ci/issues/13717)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: Optimize the slow query of the T_PIPELINE_TRIGGER_DETAIL table [Link](http://github.com/TencentBlueKing/bk-ci/issues/13783)
- [Fixed] fix: Fix the issue where publishing a copied new instance would overwrite the original instance [Link](http://github.com/TencentBlueKing/bk-ci/issues/13780)
- [Fixed] bug: Fix the pipeline template update instantiation failure [Link](http://github.com/TencentBlueKing/bk-ci/issues/13773)
- [Fixed] bug: Checking "Do not trigger during WIP stage" in the TGit trigger does not take effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/13744)
- [Fixed] feat: Optimize the search function of Creation Flow orchestration plugins [Link](http://github.com/TencentBlueKing/bk-ci/issues/13527)
- [Fixed] fix: When a variable alias contains a percent sign, editing the variable cannot be saved [Link](http://github.com/TencentBlueKing/bk-ci/issues/13740)
- [Fixed] bug: When a job's plugin executes very fast, clicking cancel sometimes fails to cancel the job [Link](http://github.com/TencentBlueKing/bk-ci/issues/13581)
- [Fixed] The file type variable upload of the pipeline gets stuck [Link](http://github.com/TencentBlueKing/bk-ci/issues/13719)
- [Fixed] bug: When a PAC pipeline has many branch versions and the official version is pushed to a later page, it cannot be executed [Link](http://github.com/TencentBlueKing/bk-ci/issues/13697)
- [Fixed] bug: Configuring a fail-continue plugin plus a plugin with the run condition "only run when a previous plugin fails" may cause the job to fail to cancel [Link](http://github.com/TencentBlueKing/bk-ci/issues/13676)

##### Log Service
- [Fixed] When configuring log storage as lucene, running a pipeline causes background errors and the page cannot find logs [Link](http://github.com/TencentBlueKing/bk-ci/issues/5007)

##### Others
- [Fixed] bug: The Creation Flow SubParameter component request parameters should prioritize the projectId/pipelineId/buildId in the plugin fields [Link](http://github.com/TencentBlueKing/bk-ci/issues/13756)

# v4.2.0-rc.8
## 2026-10-13
### Changelog since v4.2.0-rc.7
### Summary
Key changes in this release:

**Features**
- Creation Flow orchestration plugins support search
- Third-party build machines support specifying CPU/memory limits when running build tasks with Docker
- When a Gongfeng MR triggers a pipeline that requires review, the review info is synced to the Gongfeng MR
- Environment Management adds a node task detail view and supports searching nodes by batch IPs
- Project Management supports tag capability
- The BK-CI intelligent assistant supports pipeline-level sessions
- The bash plugin supports multi-line variable values when outputting variables

**Bug Fixes**
- Fixed retries potentially cancelling the latest build when only one pipeline is allowed to run at a time
- Fixed PAC template instantiation branches not being isolated by user and time, causing MRs to mix in others' changes
- Fixed abnormal build status display after a pipeline is cancelled
- Fixed YAML variable values being incorrectly parsed as integers

#### New Features

##### Pipeline
- [New] feat: Add an API to query pipeline IDs and names by permission [Link](http://github.com/TencentBlueKing/bk-ci/issues/13522)
- [New] feat: Optimize the search function of Creation Flow orchestration plugins [Link](http://github.com/TencentBlueKing/bk-ci/issues/13527)
- [New] feat: Support specifying CPU/memory limits when third-party build machines run build tasks with Docker [Link](http://github.com/TencentBlueKing/bk-ci/issues/13513)
- [New] feat: Add an API to query the tasks in the current group by mutual exclusion group name [Link](http://github.com/TencentBlueKing/bk-ci/issues/13142)
- [New] feat: Adjust the disable logic of the run button on the pipeline execution preview page [Link](http://github.com/TencentBlueKing/bk-ci/issues/13563)
- [New] feat: When a Gongfeng MR triggers a pipeline that requires review, sync the review info to the Gongfeng MR [Link](http://github.com/TencentBlueKing/bk-ci/issues/13504)

##### Repository
- [New] bug: Fix incorrect data display when switching between different repositories for repository trigger events [Link](http://github.com/TencentBlueKing/bk-ci/issues/13612)

##### Environment Management
- [New] feat: Add a node task detail view in environment management [Link](http://github.com/TencentBlueKing/bk-ci/issues/13340)
- [New] feat: Support searching nodes by batch IPs entered by the user [Link](http://github.com/TencentBlueKing/bk-ci/issues/13343)

##### Project Management
- [New] feat: Project Management supports tag capability [Link](http://github.com/TencentBlueKing/bk-ci/issues/13620)
- [New] feat: Optimize switching the project list and project list [Link](http://github.com/TencentBlueKing/bk-ci/issues/13408)

##### Agent
- [New] feat: Agent reports concurrency metric data [Link](http://github.com/TencentBlueKing/bk-ci/issues/12526)

##### Others
- [New] feat: backend.conf uses prefix matching [Link](http://github.com/TencentBlueKing/bk-ci/issues/13708)
- [New] feat: Fix quality red line security issues [Link](http://github.com/TencentBlueKing/bk-ci/issues/13665)
- [New] feat: Remove the dispatch k8s module [Link](http://github.com/TencentBlueKing/bk-ci/issues/13649)
- [New] feat: Support multi-line variable values when the bash plugin outputs variables [Link](http://github.com/TencentBlueKing/bk-ci/issues/12879)
- [New] feat: The BK-CI intelligent assistant supports pipeline-level sessions [Link](http://github.com/TencentBlueKing/bk-ci/issues/13617)

#### Improvements

##### Pipeline
- [Improved] perf: Stage retry should select "run only failed Jobs" by default [Link](http://github.com/TencentBlueKing/bk-ci/issues/11834)
- [Improved] perf: Public variable optimization [Link](http://github.com/TencentBlueKing/bk-ci/issues/13566)
- [Improved] perf: Optimize the performance of PipelineYamlService#yamlExistInDefaultBranch [Link](http://github.com/TencentBlueKing/bk-ci/issues/13521)
- [Improved] perf: Optimize the performance of com.tencent.devops.common.web.utils.ApiAccessLimitCacheManager#checkMigratingPipelines [Link](http://github.com/TencentBlueKing/bk-ci/issues/13523)
- [Improved] perf: Optimize the interaction of the input dropdown box [Link](http://github.com/TencentBlueKing/bk-ci/issues/12717)

##### Store
- [Improved] perf: Add an expiration time to the plugin runtime cache [Link](http://github.com/TencentBlueKing/bk-ci/issues/13659)
- [Improved] perf: Optimize the completeness of the plugin version list display in the Store [Link](http://github.com/TencentBlueKing/bk-ci/issues/13436)

##### Environment Management
- [Improved] perf: Add error codes to environment management [Link](http://github.com/TencentBlueKing/bk-ci/issues/13695)

##### Quality Gate
- [Improved] perf: Add a Service-mode interface to ExternalQualityResource [Link](http://github.com/TencentBlueKing/bk-ci/issues/13666)
- [Improved] perf: Automatically complete the <a> tag for quality red line metric prompts that are links, to display them as hyperlinks [Link](http://github.com/TencentBlueKing/bk-ci/issues/13606)

##### Permission Center
- [Improved] perf: Add validation when deleting project artifact quality metadata tags [Link](http://github.com/TencentBlueKing/bk-ci/issues/13670)

##### Project Management
- [Improved] perf: Optimize the sub-table routing rule allocation for the pipeline archive database [Link](http://github.com/TencentBlueKing/bk-ci/issues/13552)

##### Others
- [Improved] perf: Improve permission validation for relevant interfaces [Link](http://github.com/TencentBlueKing/bk-ci/issues/13679)
- [Improved] perf: Immediately stop the build and display error info when the container restarts [Link](http://github.com/TencentBlueKing/bk-ci/issues/13587)
- [Improved] perf: Team Creation Flow supports digital avatar nodes [Link](http://github.com/TencentBlueKing/bk-ci/issues/13600)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: PAC template instantiation branches should be isolated by user and time to avoid MRs mixing in others' changes [Link](http://github.com/TencentBlueKing/bk-ci/issues/13626)
- [Fixed] bug: When instantiating a PAC pipeline template, if there is no change and the MR is closed, the instantiation status stays "updating" [Link](http://github.com/TencentBlueKing/bk-ci/issues/13495)
- [Fixed] bug: Fix the empty value issue for boolean type variables [Link](http://github.com/TencentBlueKing/bk-ci/issues/13658)
- [Fixed] bug: Updating version references should not change the version update time [Link](http://github.com/TencentBlueKing/bk-ci/issues/13629)
- [Fixed] bug: When a PAC instantiation uses a branch version, it may not be the latest branch version [Link](http://github.com/TencentBlueKing/bk-ci/issues/13645)
- [Fixed] bug: PAC/YAML conversion hardcodes instanceFromTemplate to false, causing template quality red lines to not take effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/13650)
- [Fixed] bug: When a job's plugin executes very fast, clicking cancel sometimes fails to cancel the job [Link](http://github.com/TencentBlueKing/bk-ci/issues/13581)
- [Fixed] bug: Fix incorrect workspace description display when Docker is enabled to run build tasks [Link](http://github.com/TencentBlueKing/bk-ci/issues/13633)
- [Fixed] bug: Fix the issue that checking the markdown option in the manual review plugin does not take effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/13635)
- [Fixed] bug: When a pipeline is configured to allow only one pipeline to run at a time (cancel the running build), retry may mistakenly cancel the latest build [Link](http://github.com/TencentBlueKing/bk-ci/issues/13450)
- [Fixed] bug: PAC YAML parsing failure should not trigger execution again [Link](http://github.com/TencentBlueKing/bk-ci/issues/13623)
- [Fixed] bug: YAML variable value 2026_8_6 is parsed as integer 202686 [Link](http://github.com/TencentBlueKing/bk-ci/issues/13618)
- [Fixed] bug: PAC should use the logged-in username to get the fork repository YAML content [Link](http://github.com/TencentBlueKing/bk-ci/issues/13591)
- [Fixed] The request-selector component does not support searching variable substitution [Link](http://github.com/TencentBlueKing/bk-ci/issues/13614)
- [Fixed] bug: The SVN trigger plugin does not output the ci.repo_url context [Link](http://github.com/TencentBlueKing/bk-ci/issues/13536)
- [Fixed] bug: When registering a repository trigger, if a repository branch type variable is used, it prompts that the repository cannot be found [Link](http://github.com/TencentBlueKing/bk-ci/issues/13512)
- [Fixed] bug: Build status display issue after pipeline cancellation [Link](http://github.com/TencentBlueKing/bk-ci/issues/13579)
- [Fixed] bug: The maximum queue count configured for a pipeline does not take effect in some scenarios [Link](http://github.com/TencentBlueKing/bk-ci/issues/13499)

##### Repository
- [Fixed] bug: Fix the "current user has no platform management permission, please contact the administrator to add operation permission" prompt on the My Authorization page [Link](http://github.com/TencentBlueKing/bk-ci/issues/13589)

##### Credential Management
- [Fixed] feat: Secrets support automatic refresh [Link](http://github.com/TencentBlueKing/bk-ci/issues/12971)

##### Environment Management
- [Fixed] bugfix: Incorrect exported node data [Link](http://github.com/TencentBlueKing/bk-ci/issues/13642)
- [Fixed] bugfix: Fix node management related display bugs [Link](http://github.com/TencentBlueKing/bk-ci/issues/13491)
- [Fixed] bugfix: Dynamic environment tag selection rules [Link](http://github.com/TencentBlueKing/bk-ci/issues/13575)

##### Agent
- [Fixed] bugfix: Creation environment agent cannot be upgraded [Link](http://github.com/TencentBlueKing/bk-ci/issues/13604)
- [Fixed] bugfix: Fix the macOS agent blocking monitoring issue caused by process sleep in the new version [Link](http://github.com/TencentBlueKing/bk-ci/issues/13526)

##### Others
- [Fixed] bug: Supplement interface permissions [Link](http://github.com/TencentBlueKing/bk-ci/issues/13669)
- [Fixed] bug: An empty page number when querying the template version list generates illegal SQL OFFSET [Link](http://github.com/TencentBlueKing/bk-ci/issues/13686)
- [Fixed] bug: Fix incorrect domain when the Creation Flow jumps to the Environment Management service [Link](http://github.com/TencentBlueKing/bk-ci/issues/13631)
- [Fixed] bug: The os data for plugins that support Creation Flow cloud task environments should be empty [Link](http://github.com/TencentBlueKing/bk-ci/issues/13621)

# v4.2.0-rc.7
## 2026-09-08
### Changelog since v4.2.0-rc.6
### Summary
Key changes in this release:

**Features**
- Build steps support displaying runtime progress details
- Pipelines support public variable management, with improved compatibility, count statistics, and internationalization configuration for public variable groups
- Plugin run conditions add a "run only when a preceding plugin failed (excluding skipped failures)" condition
- Environment Management optimizes node list display and adds a cloud desktop type
- Creation Flow supports copying to personal projects by following the manifest, adds stage review locking, and Creation Environments support specifying the OS
- Added backend management capabilities for the AI module

**Bug Fixes**
- Fixed cancelled jobs during a retried build leaving a residual CANCELED status that wrongly marked the final build status as cancelled
- Fixed PAC listening incorrectly prompting an invalid configuration and allowing input
- Fixed stage reviews not skipping already-executed stages during retries
- Fixed Creation Flow scheduled triggers not executing

#### New Features

##### Pipeline
- [New] feat: build steps support displaying runtime progress details [Link](http://github.com/TencentBlueKing/bk-ci/issues/12805)
- [New] feat: pipeline public variable management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12010)
- [New] feat: plugin run conditions add the "run only when a preceding plugin failed (excluding skipped failures)" condition [Link](http://github.com/TencentBlueKing/bk-ci/issues/13429)

##### Environment Management
- [New] feat: environment - node list display optimization [Link](http://github.com/TencentBlueKing/bk-ci/issues/13384)
- [New] feat: environment adds cloud desktop type [Link](http://github.com/TencentBlueKing/bk-ci/issues/13486)

##### Others
- [New] feat: stage review locking added to creation flows initiated from imate sessions [Link](http://github.com/TencentBlueKing/bk-ci/issues/13530)
- [New] feat: supplement backend management capabilities for the AI module [Link](http://github.com/TencentBlueKing/bk-ci/issues/13535)
- [New] feat: creation flow supports copying to personal projects by following the manifest [Link](http://github.com/TencentBlueKing/bk-ci/issues/13432)
- [New] feat: creation environment supports specifying the OS [Link](http://github.com/TencentBlueKing/bk-ci/issues/13375)

#### Improvements

##### Pipeline
- [Improved] perf: validate project id when creating/editing a pipeline [Link](http://github.com/TencentBlueKing/bk-ci/issues/13475)
- [Improved] perf: supplement internationalization config for public variable group release logs [Link](http://github.com/TencentBlueKing/bk-ci/issues/13509)
- [Improved] perf: public variable group YAML parsing environment compatibility [Link](http://github.com/TencentBlueKing/bk-ci/issues/13467)
- [Improved] perf: public variable count statistics optimization [Link](http://github.com/TencentBlueKing/bk-ci/issues/13274)
- [Improved] perf: pipeline model serialization processing of variable parameters logic optimization [Link](http://github.com/TencentBlueKing/bk-ci/issues/13257)

##### Log Service
- [Improved] perf: log module supports project-aggregated statistics and circuit breaking [Link](http://github.com/TencentBlueKing/bk-ci/issues/13379)
- [Improved] perf: supplement pipeline build log interface parameters [Link](http://github.com/TencentBlueKing/bk-ci/issues/13525)

##### Others
- [Improved] bug: version experience ext code rollback [Link](http://github.com/TencentBlueKing/bk-ci/issues/13368)
- [Improved] perf: optimize service configuration [Link](http://github.com/TencentBlueKing/bk-ci/issues/13546)
- [Improved] perf: sync update build log resource openapi interface with the latest parameters [Link](http://github.com/TencentBlueKing/bk-ci/issues/13508)

#### Bug Fixes

##### Pipeline
- [Fixed] fix: when listening to PAC, it should not prompt an invalid configuration nor allow input [Link](http://github.com/TencentBlueKing/bk-ci/issues/13554)
- [Fixed] bug: stage review not skipping already-executed stages during retries [Link](http://github.com/TencentBlueKing/bk-ci/issues/13500)
- [Fixed] bug: cancelled jobs during a retried build leave a residual CANCELED status, causing the final build status to be wrongly marked as cancelled [Link](http://github.com/TencentBlueKing/bk-ci/issues/13407)
- [Fixed] bug: scheduled task parameter checkbox type gets converted to [] [Link](http://github.com/TencentBlueKing/bk-ci/issues/13472)
- [Fixed] bug: codecc channel does not limit the maximum number of pipelines [Link](http://github.com/TencentBlueKing/bk-ci/issues/13465)

##### Environment Management
- [Fixed] bug: environment management - node detail page, Agent offline records table not fully displayed and cannot scroll [Link](http://github.com/TencentBlueKing/bk-ci/issues/13496)

##### Log Service
- [Fixed] bug: exception handling for burst traffic in the log module [Link](http://github.com/TencentBlueKing/bk-ci/issues/13327)

##### Permission Center
- [Fixed] fix: the project selected by default in the permission center is incorrect [Link](http://github.com/TencentBlueKing/bk-ci/issues/13478)

##### Others
- [Fixed] bug: creation flow scheduled trigger not executing [Link](http://github.com/TencentBlueKing/bk-ci/issues/13490)

# v4.2.0-rc.6
## 2026-08-18
### Changelog since v4.2.0-rc.5
### Summary
Key changes in this release:

**Features**
- Creation Flow: support copying to personal projects by following the manifest, add start-node keywords to scheduled-trigger YAML, and optimize OpenAPI routing to no longer distinguish by project
- Matrix jobs: support manual retry of failed steps, and when retrying a failed job, only rerun the failed job instead of the entire matrix
- Log Service: add multiple query interfaces
- Repository: support user-mode interfaces to get branch and tag lists
- Store: plugin external task links support SDK reporting and canvas navigation
- Support GitHub issue assignee and label events
- Version changelog supports separation from the frontend image, with independent mounting across multiple clusters
- Build history supports hiding the actions column

**Bug Fixes**
- Fixed cancelled jobs during a retried build leaving a residual CANCELED status that wrongly marked the final build status as cancelled
- Fixed "pipeline build does not exist" error when cancelling and restarting a build (buildRestart) that replayed an already-retried build
- Fixed retries mistakenly running prior matrix jobs
- Fixed pipeline-level callbacks not being cleaned up after the start events were cleared

#### New Features

##### Pipeline
- [New] feat: steps under a matrix job support manual retry on failure [Link](http://github.com/TencentBlueKing/bk-ci/issues/10780)

##### Repository
- [New] feat: support user-mode interfaces to get repository branch list / tag list [Link](http://github.com/TencentBlueKing/bk-ci/issues/13013)

##### Store
- [New] feat: plugin external task link SDK reporting and canvas navigation [Link](http://github.com/TencentBlueKing/bk-ci/issues/13312)

##### Log Service
- [New] feat: Log Service adds multiple query interfaces [Link](http://github.com/TencentBlueKing/bk-ci/issues/13230)

##### Others
- [New] bug: support GitHub issue assignee and label events [Link](http://github.com/TencentBlueKing/bk-ci/issues/13404)
- [New] feat: Creation Flow supports copying to personal projects by following the manifest [Link](http://github.com/TencentBlueKing/bk-ci/issues/13432)
- [New] feat: add an OP interface to modify the maximum number of pipelines under a project [Link](http://github.com/TencentBlueKing/bk-ci/issues/13423)
- [New] feat: when retrying a failed job, if it is a matrix job, support rerunning only the failed job instead of the whole matrix [Link](http://github.com/TencentBlueKing/bk-ci/issues/10799)
- [New] feat: Creation Flow scheduled-trigger YAML adds start-node keywords [Link](http://github.com/TencentBlueKing/bk-ci/issues/13309)
- [New] Support hiding the actions column in build history table settings [Link](http://github.com/TencentBlueKing/bk-ci/issues/13376)
- [New] feat: version changelog supports separation from the frontend image, enabling independent mounting across multiple clusters [Link](http://github.com/TencentBlueKing/bk-ci/issues/13363)

#### Improvements

##### Pipeline
- [Improved] perf: [PAC] use the user-entered description for the MR title when publishing pipelines/templates [Link](http://github.com/TencentBlueKing/bk-ci/issues/13444)

##### Others
- [Improved] pref: Creation Flow OpenAPI requests no longer route to different clusters by project [Link](http://github.com/TencentBlueKing/bk-ci/issues/13410)
- [Improved] chore: upgrade devopsScm to 1.1.10 [Link](http://github.com/TencentBlueKing/bk-ci/issues/13373)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: draftVersion duplication under concurrent/same-second draft saves causes primary key conflict in T_PIPELINE_RESOURCE_DRAFT_VERSION [Link](http://github.com/TencentBlueKing/bk-ci/issues/13459)
- [Fixed] bug: TAPD API-created requirements/bugs lack the ci.event_url variable [Link](http://github.com/TencentBlueKing/bk-ci/issues/13405)
- [Fixed] bug: when a PAC template instantiates a pipeline triggered from the repository, checkbox/multi-select dropdown default values are broken into [] [Link](http://github.com/TencentBlueKing/bk-ci/issues/13447)
- [Fixed] bug: remove sub-pipeline branch version validation when saving pipelines/templates [Link](http://github.com/TencentBlueKing/bk-ci/issues/13412)
- [Fixed] bug: [PAC] branch version execution should use the branch version settings [Link](http://github.com/TencentBlueKing/bk-ci/issues/12697)
- [Fixed] bug: optimize text when trigger event has no permission [Link](http://github.com/TencentBlueKing/bk-ci/issues/13103)
- [Fixed] bug: pipeline-level callback is not cleaned up after the start events are cleared [Link](http://github.com/TencentBlueKing/bk-ci/issues/13313)

##### Others
- [Fixed] bug: fix draft save validation error showing function source code [Link](http://github.com/TencentBlueKing/bk-ci/issues/13454)
- [Fixed] Fix real-time updates in the Creative Stream embedded view [Link](http://github.com/TencentBlueKing/bk-ci/issues/13426)
- [Fixed] bug: cancel API interception of non-formal pipeline versions [Link](http://github.com/TencentBlueKing/bk-ci/issues/13402)
- [Fixed] bug: resource lock errors when converting YAML to UI with variables [Link](http://github.com/TencentBlueKing/bk-ci/issues/13421)
- [Fixed] fix: cancelling and restarting a build (buildRestart) that replays an already-retried build reports "pipeline build [xxx] does not exist" [Link](http://github.com/TencentBlueKing/bk-ci/issues/13430)
- [Fixed] bug: publishing a template with the same name fails when the branch version/version is behind [Link](http://github.com/TencentBlueKing/bk-ci/issues/13427)
- [Fixed] bug: retries mistakenly run prior matrix jobs [Link](http://github.com/TencentBlueKing/bk-ci/issues/13084)
- [Fixed] fix: refresh timer trigger start-parameter options after flow variable changes [Link](http://github.com/TencentBlueKing/bk-ci/issues/13413)
- [Fixed] bugfix: environment management start/stop function overridden, dynamic environments not started/stopped [Link](http://github.com/TencentBlueKing/bk-ci/issues/13398)
- [Fixed] bug: a cancelled Job during a retried build leaves a residual CANCELED status, causing the final build status to be wrongly marked as cancelled [Link](http://github.com/TencentBlueKing/bk-ci/issues/13407)
- [Fixed] Fix boolean pipeline variable default value handling [Link](http://github.com/TencentBlueKing/bk-ci/issues/13329)
- [Fixed] bug: optimize Creation Flow plugin query by specified OS [Link](http://github.com/TencentBlueKing/bk-ci/issues/13396)
- [Fixed] bug: draft overwrite warning popup fetches an incorrect unpublished draft version number [Link](http://github.com/TencentBlueKing/bk-ci/issues/13387)
- [Fixed] bug: adjust yaml schema $.concurrency.queue-length default length to 200 [Link](http://github.com/TencentBlueKing/bk-ci/issues/13292)
- [Fixed] bug: after adding a variable (set runtime read-only) to a template, the instance cannot modify the variable value on update [Link](http://github.com/TencentBlueKing/bk-ci/issues/13369)
- [Fixed] Optimize artifact download preparation text spacing [Link](http://github.com/TencentBlueKing/bk-ci/issues/13328)

# v4.2.0-rc.5
## 2026-08-04
### Changelog since v4.2.0-rc.4
### Summary
Key changes in this release:

**Features**
- Creation Flow: support Creation Flow management; Creation Flow environments and creation environments support system attributes and specified OS
- Support storage and query of pipeline metadata for image artifacts
- Pipeline group management: provide Apigw interfaces for pipeline group management and optimize pipeline group display
- Repository trigger flow changed from serial to parallel pipeline execution
- Review plugin supports sending reminders to specific users
- Optimize concurrent draft editing interaction
- Provide some cloud-dev OpenAPI interfaces
- GONGFENGSCAN (Gongfeng Commit Check) uses the CodeCC result URL

**Bug Fixes**
- Fixed timed task deletion failure causing Quartz RAMJobStore memory leak
- Fixed template instance upgrade with parameter type changes triggering infinite updates and crashing the page
- Fixed webhook build parameter overflow discarding the entire payload (now only drops oversized environment variables)
- Fixed PAC-instantiated YAML pipelines showing abnormal status when deleted or when the YAML format is invalid

#### New Features

##### Pipeline
- [New] feat: optimize concurrent draft editing interaction [Link](http://github.com/TencentBlueKing/bk-ci/issues/10553)
- [New] feat: support storage and query of pipeline metadata for image artifacts [Link](http://github.com/TencentBlueKing/bk-ci/issues/13160)
- [New] feat: GONGFENGSCAN (Gongfeng Commit Check) uses the CodeCC result URL [Link](http://github.com/TencentBlueKing/bk-ci/issues/13253)
- [New] feat: optimize repository trigger flow: serial to parallel pipeline execution [Link](http://github.com/TencentBlueKing/bk-ci/issues/13186)

##### Environment Management
- [New] feat: Creation Flow environment supports system attributes [Link](http://github.com/TencentBlueKing/bk-ci/issues/13282)
- [New] feat: optimize task list for environments/nodes under environment management [Link](http://github.com/TencentBlueKing/bk-ci/issues/13269)
- [New] feat: third-party build machine Docker supports no-mount keywords [Link](http://github.com/TencentBlueKing/bk-ci/issues/13251)

##### Others
- [New] feat: review plugin supports sending reminders to specific users [Link](http://github.com/TencentBlueKing/bk-ci/issues/13382)
- [New] feat: creation environment supports specified OS [Link](http://github.com/TencentBlueKing/bk-ci/issues/13324)
- [New] feat: Creation Flow management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12414)
- [New] feat: provide Apigw interfaces for pipeline group management [Link](http://github.com/TencentBlueKing/bk-ci/issues/13289)
- [New] feat: provide some cloud-dev OpenAPI interfaces [Link](http://github.com/TencentBlueKing/bk-ci/issues/13279)

#### Improvements
- [Improved] pref: improve store upload filename validation [Link](http://github.com/TencentBlueKing/bk-ci/issues/13027)
- [Improved] pref: CodeCC rule set id conversion [Link](http://github.com/TencentBlueKing/bk-ci/issues/13354)
- [Improved] pref: add per-candidate total execution timeout to AI model failover [Link](http://github.com/TencentBlueKing/bk-ci/issues/13255)
- [Improved] pref: strengthen AI's ability to locate sub-pipeline builds [Link](http://github.com/TencentBlueKing/bk-ci/issues/13262)
- [Improved] perf: optimize pipeline group display [Link](http://github.com/TencentBlueKing/bk-ci/issues/12943)
- [Improved] perf: optimize required-field check strategy when setting matrix jobs via UI [Link](http://github.com/TencentBlueKing/bk-ci/issues/12957)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: fix webhook build parameter overflow handling - drop oversized environment variables instead of the whole payload [Link](http://github.com/TencentBlueKing/bk-ci/issues/13356)
- [Fixed] bug: timed task deletion failure causing Quartz RAMJobStore memory leak [Link](http://github.com/TencentBlueKing/bk-ci/issues/13352)
- [Fixed] bug: optimize template instantiation message when scheduled trigger repository does not exist [Link](http://github.com/TencentBlueKing/bk-ci/issues/13346)
- [Fixed] bug: repository branch parameter type not repopulated from previous build parameters [Link](http://github.com/TencentBlueKing/bk-ci/issues/13336)
- [Fixed] bug: [PAC] deleted YAML pipelines should be removed from the YAML pipeline group [Link](http://github.com/TencentBlueKing/bk-ci/issues/12870)
- [Fixed] bug: PAC-instantiated pipelines stay in "upgrading" status when YAML format is invalid [Link](http://github.com/TencentBlueKing/bk-ci/issues/13261)
- [Fixed] bug: template instance upgrade with parameter type changes triggers infinite updates and crashes the page [Link](http://github.com/TencentBlueKing/bk-ci/issues/13294)
- [Fixed] bug: [PAC] finding the pipeline version for the default branch YAML should not require checking whether the version is active [Link](http://github.com/TencentBlueKing/bk-ci/issues/13295)
- [Fixed] bug: clicking artifacts whose name contains '#' on the build artifact page has no effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/13270)

##### Repository
- [Fixed] bug: platform-managed GitHub config not taking effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/13231)

##### Environment Management
- [Fixed] bugfix: add node compatibility logic fix [Link](http://github.com/TencentBlueKing/bk-ci/issues/13355)
- [Fixed] bug: job execution page scrollbar disappears [Link](http://github.com/TencentBlueKing/bk-ci/issues/13254)

##### Log Service
- [Fixed] bug: exception handling for sudden traffic spikes in the log module [Link](http://github.com/TencentBlueKing/bk-ci/issues/13327)

##### Project Management
- [Fixed] bug: the total service count shown in the homepage menu does not match the actual displayed count [Link](http://github.com/TencentBlueKing/bk-ci/issues/13322)
- [Fixed] bug: project route publish batch interface supports passing project blacklist and project enable params [Link](http://github.com/TencentBlueKing/bk-ci/issues/13319)

##### Dispatch
- [Fixed] bugfix: third-party build redirect link issue [Link](http://github.com/TencentBlueKing/bk-ci/issues/13301)

##### Others
- [Fixed] bug: optimize GitApi trigger judgment [Link](http://github.com/TencentBlueKing/bk-ci/issues/13392)
- [Fixed] bug: Creation Flow draft save occasionally reverts to old orchestration; version delete confirmation dialog blocked by sidebar [Link](http://github.com/TencentBlueKing/bk-ci/issues/13386)
- [Fixed] bug: fix v4_user_repository_get and v4_app_repository_get APIs cannot query repository aliases [Link](http://github.com/TencentBlueKing/bk-ci/issues/13308)
- [Fixed] bugfix: fix start/stop node openapi [Link](http://github.com/TencentBlueKing/bk-ci/issues/13287)
- [Fixed] bug: the "Add Variable" panel field should be named "Variable Name" instead of "Variable ID" [Link](http://github.com/TencentBlueKing/bk-ci/issues/13246)

# v4.2.0-rc.4
## 2026-07-16
### Changelog since v4.2.0-rc.3
### Summary
Key changes in this release:

**Features**
- Creation Flow phase 1: management, visibility scope, workspace, YAML bidirectional conversion, repository event triggers, and third-party build agents
- Pipelines support TAPD event triggers (phase 1)
- Support copying pipelines across projects
- Support pipeline public variable management
- Support custom parameter types and list parameter types for complex inputs
- Store supports project-level visibility scope and version changelog display
- Environment management refactor: node enable/disable supports reason notes and operation logs

**Bug Fixes**
- Fixed deleting early pipeline versions that could remove a version still used by a stuck build
- Fixed build environment auto-retry not releasing the reuse lock
- Fixed failed plugins that could not be retried or skipped when a later plugin runs only if previous plugins failed

#### New Features

##### Pipeline
- [New] feat: Support phase 1 of TAPD event triggering [Link](http://github.com/TencentBlueKing/bk-ci/issues/12959)
- [New] feat: Generate AI summaries when publishing regular pipelines [Link](http://github.com/TencentBlueKing/bk-ci/issues/13100)
- [New] feat: Support copying pipelines across projects [Link](http://github.com/TencentBlueKing/bk-ci/issues/12918)
- [New] feat: Support more operators for variable condition display [Link](http://github.com/TencentBlueKing/bk-ci/issues/12335)
- [New] feat: Python plugin supports running in an isolated virtual environment when compiling and executing [Link](http://github.com/TencentBlueKing/bk-ci/issues/12656)
- [New] feat: Support retrieving sub-pipeline startup parameters by channel [Link](http://github.com/TencentBlueKing/bk-ci/issues/13155)
- [New] feat: Refactor the build environment [Link](http://github.com/TencentBlueKing/bk-ci/issues/13050)
- [New] feat: Support repository event triggering for creation flows [Link](http://github.com/TencentBlueKing/bk-ci/issues/12842)
- [New] feat: Provide custom parameter types and list parameter types to facilitate entering complex parameters [Link](http://github.com/TencentBlueKing/bk-ci/issues/12689)
- [New] feat: Support retrieving the list of pipelines the user has permission for by channel [Link](http://github.com/TencentBlueKing/bk-ci/issues/13115)
- [New] feat: Validate circular dependency of sub-pipelines when saving a pipeline [Link](http://github.com/TencentBlueKing/bk-ci/issues/10479)
- [New] feat: Add node IP response fields to the build history API [Link](http://github.com/TencentBlueKing/bk-ci/issues/13009)
- [New] feat: Support starting via the API by specifying a trigger plugin [Link](http://github.com/TencentBlueKing/bk-ci/issues/12828)
- [New] feat: Platform management - register events [Link](http://github.com/TencentBlueKing/bk-ci/issues/12379)
- [New] feat: Pipeline public variable management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12010)

##### Repository
- [New] feat: Associated repositories can adjust the repository URL within their original configuration [Link](http://github.com/TencentBlueKing/bk-ci/issues/13130)

##### Store
- [New] feat: Unified switch of Store comment-related APIs to public APIs [Link](http://github.com/TencentBlueKing/bk-ci/issues/13242)
- [New] feat: Store - support setting visibility scope by BlueKing project [Link](http://github.com/TencentBlueKing/bk-ci/issues/13080)
- [New] feat: Store - support application installation paths and installation methods [Link](http://github.com/TencentBlueKing/bk-ci/issues/13105)
- [New] Store: Support displaying version logs [Link](http://github.com/TencentBlueKing/bk-ci/issues/1761)
- [New] feat: Store plugin homepage API supports filtering data by service scope [Link](http://github.com/TencentBlueKing/bk-ci/issues/12785)
- [New] feat: OP supports modifying a plugin's "Applicable Scope" [Link](http://github.com/TencentBlueKing/bk-ci/issues/12803)

##### Environment Management
- [New] feat: Add reason descriptions and operation logs when disabling/enabling nodes in the build environment [Link](http://github.com/TencentBlueKing/bk-ci/issues/12764)
- [New] Add skip policies for build nodes and deployment nodes [Link](http://github.com/TencentBlueKing/bk-ci/issues/13145)
- [New] feat: Node filtering in environment management supports filtering by node status [Link](http://github.com/TencentBlueKing/bk-ci/issues/12851)
- [New] feat: Add the node list returned by the creation flow trigger environment [Link](http://github.com/TencentBlueKing/bk-ci/issues/13064)
- [New] feat: Create environment/node management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12389)
- [New] feat: Team creation flow third-party machine related [Link](http://github.com/TencentBlueKing/bk-ci/issues/13004)
- [New] feat: Refactor environment management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12416)

##### Log Service
- [New] feat: Add various query interfaces to the log service [Link](http://github.com/TencentBlueKing/bk-ci/issues/13230)

##### Quality Red Line
- [New] feat: The CodeCC metric jump link in CodeCC comments on Gongfeng MRs prioritizes the configured logPrompt [Link](http://github.com/TencentBlueKing/bk-ci/issues/13137)

##### Permission Center
- [New] feat: Support migrating project-level user groups and members to other projects [Link](http://github.com/TencentBlueKing/bk-ci/issues/13109)

##### Others
- [New] feat: Optimize task list of environments/nodes under environment management [Link](http://github.com/TencentBlueKing/bk-ci/issues/13269)
- [New] feat: Creation flow management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12414)
- [New] feat: Creation flows support workspaces [Link](http://github.com/TencentBlueKing/bk-ci/issues/13208)
- [New] feat: Creation flows support YAML conversion [Link](http://github.com/TencentBlueKing/bk-ci/issues/12862)
- [New] feat: Add permission checks for the trigger user and machine when starting a team creation flow [Link](http://github.com/TencentBlueKing/bk-ci/issues/13139)
- [New] Return the corresponding host for the report URL based on the request source [Link](http://github.com/TencentBlueKing/bk-ci/issues/13135)
- [New] feat: Add an API Gateway interface for querying project members by condition [Link](http://github.com/TencentBlueKing/bk-ci/issues/13094)
- [New] feat: Add a session ID system variable when starting a creation flow [Link](http://github.com/TencentBlueKing/bk-ci/issues/13014)
- [New] feat: Provide an OpenAPI interface for retrieving plugin YAML files [Link](http://github.com/TencentBlueKing/bk-ci/issues/12977)
- [New] feat: Add a visibility scope to creation flows [Link](http://github.com/TencentBlueKing/bk-ci/issues/12823)
- [New] feat: Creation flow phase 1 [Link](http://github.com/TencentBlueKing/bk-ci/issues/12400)
- [New] feat: Automatically add AI descriptions when publishing creation flows [Link](http://github.com/TencentBlueKing/bk-ci/issues/12825)
- [New] feat: Creation flow - third-party machines [Link](http://github.com/TencentBlueKing/bk-ci/issues/12354)

#### Improvements

##### Pipeline
- [Improved] perf: Add cleanup reminders to the recycle bin [Link](http://github.com/TencentBlueKing/bk-ci/issues/13171)
- [Improved] perf: Reduce access frequency for Redis hot keys [Link](http://github.com/TencentBlueKing/bk-ci/issues/12488)

##### Store
- [Improved] perf: Optimize the plugin feature whitelist cache mechanism [Link](http://github.com/TencentBlueKing/bk-ci/issues/13244)
- [Improved] perf: Auto-update fixes stale plugin run info cache [Link](http://github.com/TencentBlueKing/bk-ci/issues/13213)
- [Improved] perf: Adjust creation flow plugin category information [Link](http://github.com/TencentBlueKing/bk-ci/issues/12819)

##### Permission Center
- [Improved] perf: Optimize department validation after removing users from a project [Link](http://github.com/TencentBlueKing/bk-ci/issues/13164)

##### Others
- [Improved] perf: Click to batch display batch task history [Link](http://github.com/TencentBlueKing/bk-ci/issues/13267)
- [Improved] perf: Optimize the BK-CI intelligent assistant's analysis of pipeline error scenarios [Link](http://github.com/TencentBlueKing/bk-ci/issues/13219)
- [Improved] perf: Optimize plugin permission checks under creation flows [Link](http://github.com/TencentBlueKing/bk-ci/issues/13190)
- [Improved] perf: Enhance the BK-CI intelligent assistant's capability to analyze user permissions [Link](http://github.com/TencentBlueKing/bk-ci/issues/13117)
- [Improved] perf: Support routing some CodeCC interfaces to corresponding clusters by specified tag [Link](http://github.com/TencentBlueKing/bk-ci/issues/13129)
- [Improved] perf: Support a switch to control whether to write monitoring data to InfluxDB [Link](http://github.com/TencentBlueKing/bk-ci/issues/13077)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: Incorrect format validation for the trigger-conf.variables parameter in scheduled trigger YAML configuration [Link](http://github.com/TencentBlueKing/bk-ci/issues/13192)
- [Fixed] Bug: Pipeline Code (YAML) edit mode: a blank panel at the bottom obscures the horizontal scrollbar when a code line is long, preventing horizontal scrolling/selection [Link](http://github.com/TencentBlueKing/bk-ci/issues/13232)
- [Fixed] bug: Deleting early pipeline version records might delete the version currently stuck in a build [Link](http://github.com/TencentBlueKing/bk-ci/issues/13218)
- [Fixed] bugfix: Build environment auto-retry failed to release the reuse lock [Link](http://github.com/TencentBlueKing/bk-ci/issues/13214)
- [Fixed] feat: Optimize sub-pipeline access [Link](http://github.com/TencentBlueKing/bk-ci/issues/13003)
- [Fixed] Fix missing add trigger action for imported pipeline drafts [Link](http://github.com/TencentBlueKing/bk-ci/issues/13202)
- [Fixed] bug: A plugin whose run condition is "Run only when a preceding plugin fails" prevents the preceding failed plugin from being retried or skipped [Link](http://github.com/TencentBlueKing/bk-ci/issues/13167)
- [Fixed] bug: Re-validate plugin visibility when instantiating Store templates [Link](http://github.com/TencentBlueKing/bk-ci/issues/13170)
- [Fixed] bug: The baseline version of a template draft may not be the latest official version [Link](http://github.com/TencentBlueKing/bk-ci/issues/13125)
- [Fixed] bug: Editing a template via code mode may turn other variables into input parameters [Link](http://github.com/TencentBlueKing/bk-ci/issues/13126)
- [Fixed] bug: Modifying as-instance-input via template code mode did not take effect [Link](http://github.com/TencentBlueKing/bk-ci/issues/13113)
- [Fixed] fix: Display issue with the duration of a running step on the build detail page [Link](http://github.com/TencentBlueKing/bk-ci/issues/9705)

##### Store
- [Fixed] bug: When searching by keyword on the plugin selection page in a pipeline, if the result set is large, some plugins may fail to display properly [Link](http://github.com/TencentBlueKing/bk-ci/issues/12808)
- [Fixed] bug: Old configurations were not fully cleaned when reducing the service scope while modifying plugin basic information [Link](http://github.com/TencentBlueKing/bk-ci/issues/13182)

##### Environment Management
- [Fixed] bugfix: Fix creation flow environment related bugs [Link](http://github.com/TencentBlueKing/bk-ci/issues/13225)
- [Fixed] bugfix: Global agent acquisition failure caused tasks to be un-cancelable [Link](http://github.com/TencentBlueKing/bk-ci/issues/13193)
- [Fixed] fix: Incorrect node count in the environment management node list [Link](http://github.com/TencentBlueKing/bk-ci/issues/13151)

##### Others
- [Fixed] bug: Job execution page scrollbar disappeared [Link](http://github.com/TencentBlueKing/bk-ci/issues/13254)
- [Fixed] bug: Fix creation flow trigger bug [Link](http://github.com/TencentBlueKing/bk-ci/issues/13226)
- [Fixed] bug: When viewing plugin details, if under the creation flow service, clicking through to the Store should go to the creation flow plugin [Link](http://github.com/TencentBlueKing/bk-ci/issues/13228)
- [Fixed] bug: Handle permission logic that was missed for channel-based validation in creation flows [Link](http://github.com/TencentBlueKing/bk-ci/issues/13239)
- [Fixed] feat: Support specifying a custom workspace for creation-flow Job [Link](http://github.com/TencentBlueKing/bk-ci/issues/13209)
- [Fixed] bug: Node information of creation flows triggered by WEB_HOOK type was not persisted [Link](http://github.com/TencentBlueKing/bk-ci/issues/13187)

# v4.2.0-rc.3
## 2026-06-08
### Changelog since v4.2.0-rc.2
#### New Features

##### Pipeline
- [New] feat: PAC pipelines support specifying branches [Link](http://github.com/TencentBlueKing/bk-ci/issues/12635)

##### Environment Management
- [New] feat: Refactor environment management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12416)
- [New] feat: Create environment/node management [Link](http://github.com/TencentBlueKing/bk-ci/issues/12389)

##### Permission Center
- [New] feat: Add AI companion APIs for permission member governance, issue #13019 [Link](http://github.com/TencentBlueKing/bk-ci/issues/13019)

##### Project Management
- [New] feat: Support personal projects [Link](http://github.com/TencentBlueKing/bk-ci/issues/12852)

##### Others
- [New] feat: Provide a build API for plugins to retrieve the raw configuration of the current step [Link](http://github.com/TencentBlueKing/bk-ci/issues/12953)
- [New] feat: BK-CI intelligent assistant supports multi-channel LLM configuration, user model configuration, and failover [Link](http://github.com/TencentBlueKing/bk-ci/issues/12958)
- [New] feat: Integrate CodeCC rule sets with the permission center [Link](http://github.com/TencentBlueKing/bk-ci/issues/12981)
- [New] feat: Customize scheduling priority for third-party build machine clusters [Link](http://github.com/TencentBlueKing/bk-ci/issues/2680)
- [New] feat: Optimize dependency package version upgrades [Link](http://github.com/TencentBlueKing/bk-ci/issues/12951)
- [New] fix: Fix startup failure caused by missing interface implementation in the project module [Link](http://github.com/TencentBlueKing/bk-ci/issues/1285)

#### Improvements

##### Permission Center
- [Improved] perf: Optimize permission application and handover scenarios [Link](http://github.com/TencentBlueKing/bk-ci/issues/13026)

##### Others
- [Improved] docs: Link the CodeCC repository [Link](http://github.com/TencentBlueKing/bk-ci/issues/13075)
- [Improved] perf: Optimize gap lock handling for the T_PIPELINE_WEBHOOK_QUEUE table [Link](http://github.com/TencentBlueKing/bk-ci/issues/13052)
- [Improved] perf: Optimize metrics data reporting [Link](http://github.com/TencentBlueKing/bk-ci/issues/13000)
- [Improved] perf: Optimize copyright notices [Link](http://github.com/TencentBlueKing/bk-ci/issues/12988)
- [Improved] perf: Optimize Skill documents with progressive disclosure to reduce context usage and unify structure [Link](http://github.com/TencentBlueKing/bk-ci/issues/12948)
- [Improved] perf: Optimize the ZIP decompression utility [Link](http://github.com/TencentBlueKing/bk-ci/issues/12960)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: Incorrect latest template version when exporting templates [Link](http://github.com/TencentBlueKing/bk-ci/issues/13049)
- [Fixed] bug: Remove constant parameters when validating required fields during template instantiation [Link](http://github.com/TencentBlueKing/bk-ci/issues/13039)
- [Fixed] bug: Trigger event descriptions are assembled on the frontend [Link](http://github.com/TencentBlueKing/bk-ci/issues/12969)

##### Credential Management
- [Fixed] bug: Configure secrets using placeholders [Link](http://github.com/TencentBlueKing/bk-ci/issues/12971)

##### Others
- [Fixed] bug: Fix 401 error when publishing PAC without permission [Link](http://github.com/TencentBlueKing/bk-ci/issues/13020)
- [Fixed] bug: Fix agent log singleton output task ID confusion and frontend after API issues [Link](http://github.com/TencentBlueKing/bk-ci/issues/12970)
- [Fixed] bug: AI chat AG-UI stream occasionally missing RUN_FINISHED, causing frontend sessions to remain in running state [Link](http://github.com/TencentBlueKing/bk-ci/issues/12994)
- [Fixed] bug: URLs were not converted to hyperlinks when pipeline build notifications with group messages were converted to Markdown [Link](http://github.com/TencentBlueKing/bk-ci/issues/13044)
- [Fixed] bugfix: Fix some issues in the new third-party machine mode [Link](http://github.com/TencentBlueKing/bk-ci/issues/12945)
- [Fixed] fix: Upgrade frontend dependency versions [Link](http://github.com/TencentBlueKing/bk-ci/issues/12965)
- [Fixed] bug: Optimize the HTTP utility for callback calls [Link](http://github.com/TencentBlueKing/bk-ci/issues/12961)

# v4.2.0-rc.2
## 2026-05-15
### Changelog since v4.2.0-rc.1
#### New Features

##### Pipeline
- [New] feat: Support retrieving pipeline failure details [Link](http://github.com/TencentBlueKing/bk-ci/issues/12873)
- [New] feat: Fix encryption issue when sensitive fields are not set [Link](http://github.com/TencentBlueKing/bk-ci/issues/12871)
- [New] feat: Automatically install plugins for constraint-mode templates triggered by source template upgrades [Link](http://github.com/TencentBlueKing/bk-ci/issues/12896)
- [New] feature: Add default images for pipeline jobs, issue #1108 [Link](http://github.com/TencentBlueKing/bk-ci/issues/1265)

##### Store
- [New] feat: Support sending Store plugin comment and review notifications to groups [Link](http://github.com/TencentBlueKing/bk-ci/issues/12655)
- [New] Store: Support displaying version logs [Link](http://github.com/TencentBlueKing/bk-ci/issues/1761)

##### Permission Center
- [New] feat: Add labels and prompts for groups that cannot be proactively joined when applying for permissions [Link](http://github.com/TencentBlueKing/bk-ci/issues/12436)

##### Project Management
- [New] feat: Add an Ops API for setting the system default cluster [Link](http://github.com/TencentBlueKing/bk-ci/issues/12804)
- [New] feat: Optimize project ownership information entry [Link](http://github.com/TencentBlueKing/bk-ci/issues/12527)

##### Agent
- [New] feat: Agent reports concurrency metric data [Link](http://github.com/TencentBlueKing/bk-ci/issues/12526)
- [New] feat: Support `--network` and `--user` for third-party build machines using the Docker runtime [Link](http://github.com/TencentBlueKing/bk-ci/issues/12832)
- [New] feat: Support nohead for macOS agents [Link](http://github.com/TencentBlueKing/bk-ci/issues/12809)
- [New] feat: Support MCP for agents [Link](http://github.com/TencentBlueKing/bk-ci/issues/12653)

##### Others
- [New] feat: Remove the telegraf dependency from third-party build machines [Link](http://github.com/TencentBlueKing/bk-ci/issues/12895)
- [New] feat: Harden login debugging authentication [Link](http://github.com/TencentBlueKing/bk-ci/issues/12924)
- [New] feat: Support using user sessions under Windows services [Link](http://github.com/TencentBlueKing/bk-ci/issues/12765)
- [New] feat: Support BK-CI intelligent assistant [Link](http://github.com/TencentBlueKing/bk-ci/issues/12737)
- [New] BlueKing security governance: SAST scan fixes [Link](http://github.com/TencentBlueKing/bk-ci/issues/12884)
- [New] feat: Pipeline real-time monitoring overview page [Link](http://github.com/TencentBlueKing/bk-ci/issues/12497)
- [New] feat: Replace the Docker SDK with Docker CLI for agents to avoid dependency version issues caused by daemon upgrades [Link](http://github.com/TencentBlueKing/bk-ci/issues/12791)
- [New] Fix compilation errors, issue #171 [Link](http://github.com/TencentBlueKing/bk-ci/issues/176)

#### Improvements

##### Pipeline
- [Improved] perf: Reduce access frequency for Redis hot keys [Link](http://github.com/TencentBlueKing/bk-ci/issues/12488)

##### Store
- [Improved] perf: Redownload and overwrite damaged plugin cache files on build machines from the repository [Link](http://github.com/TencentBlueKing/bk-ci/issues/12447)

##### Permission Center
- [Improved] perf: Optimize the agent permission renewal application API [Link](http://github.com/TencentBlueKing/bk-ci/issues/12929)
- [Improved] perf: Stop sending permission renewal reminders for disabled projects [Link](http://github.com/TencentBlueKing/bk-ci/issues/12475)

##### Others
- [Improved] perf: Optimize pipeline build data cleanup [Link](http://github.com/TencentBlueKing/bk-ci/issues/12797)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: PAC scheduled trigger creation reported that the PAC listener scheduled trigger configuration was invalid because PAC was not enabled for the current pipeline [Link](http://github.com/TencentBlueKing/bk-ci/issues/12946)
- [Fixed] bug: Publishing PAC pipelines should submit repository changes as the publisher [Link](http://github.com/TencentBlueKing/bk-ci/issues/12846)
- [Fixed] Parameters were not saved after modifying them and switching instances during batch template instance upgrades [Link](http://github.com/TencentBlueKing/bk-ci/issues/12939)
- [Fixed] bug: Regular pipelines could be changed to constraint-mode pipelines [Link](http://github.com/TencentBlueKing/bk-ci/issues/12933)
- [Fixed] bug: Templates copied from instantiated pipelines could not be edited after being copied as template instances [Link](http://github.com/TencentBlueKing/bk-ci/issues/12899)
- [Fixed] bug: Automatic retry did not take effect after the manual review plugin timed out [Link](http://github.com/TencentBlueKing/bk-ci/issues/11661)
- [Fixed] bug: Renaming a PAC YAML file should not delete the old pipeline and create a new one [Link](http://github.com/TencentBlueKing/bk-ci/issues/12658)
- [Fixed] bug: Webhook registration failed in SELF mode for PAC pipelines [Link](http://github.com/TencentBlueKing/bk-ci/issues/12874)
- [Fixed] bug: Editing instantiated pipelines incorrectly prompted required-value errors for constants or other variables [Link](http://github.com/TencentBlueKing/bk-ci/issues/12921)
- [Fixed] bug: Permission check details for child pipeline plugins were not surfaced during template instantiation [Link](http://github.com/TencentBlueKing/bk-ci/issues/12891)

##### Repository
- [Fixed] bug: Change the ExternalCodeccRepoResource API to service mode [Link](http://github.com/TencentBlueKing/bk-ci/issues/12892)

##### Others
- [Fixed] bugfix: Fix some issues in the new third-party build machine mode [Link](http://github.com/TencentBlueKing/bk-ci/issues/12945)

# v4.2.0-rc.1
## 2026-04-21
### Changelog since v4.1.0
#### New Features

##### Pipeline
- [New] feat: Tag event triggers support action filtering [Link](http://github.com/TencentBlueKing/bk-ci/issues/12670)
- [New] feat: The review comment in the manual review plugin can now be configured as required [Link](http://github.com/TencentBlueKing/bk-ci/issues/12810)

##### Store
- [New] feat: Support signatures for Go plugin installation packages [Link](http://github.com/TencentBlueKing/bk-ci/issues/12694)

##### Project Management
- [New] feat: Support hiding project properties [Link](http://github.com/TencentBlueKing/bk-ci/issues/12796)
- [New] feat: Support enabling/disabling shared artifact capability at the project level [Link](http://github.com/TencentBlueKing/bk-ci/issues/12592)

##### Others
- [New] feat: RedisLock supports a dedicated Redis instance [Link](http://github.com/TencentBlueKing/bk-ci/issues/12508)

#### Improvements

##### Pipeline
- [Improved] perf: Adjust the built-in pipeline parameter list [Link](http://github.com/TencentBlueKing/bk-ci/issues/12859)

##### Store
- [Improved] perf: Optimize Store template installation [Link](http://github.com/TencentBlueKing/bk-ci/issues/12837)
- [Improved] perf: Optimize Store template installation [Link](http://github.com/TencentBlueKing/bk-ci/issues/12771)

##### Permission Center
- [Improved] perf: Optimize the display of member and organization statistics in user groups, and improve long user group name display [Link](http://github.com/TencentBlueKing/bk-ci/issues/12798)

##### Others
- [Improved] bug: OpenAPI lightweight pipeline build history retrieval did not sort query results [Link](http://github.com/TencentBlueKing/bk-ci/issues/12830)

#### Bug Fixes

##### Pipeline
- [Fixed] bug: Instance update could cause labels to be lost [Link](http://github.com/TencentBlueKing/bk-ci/issues/12863)
- [Fixed] bug: Deleting pipeline labels did not update dynamic pipeline groups [Link](http://github.com/TencentBlueKing/bk-ci/issues/12831)
- [Fixed] bug: Some partitioned table SQL queries lacked partition key conditions [Link](http://github.com/TencentBlueKing/bk-ci/issues/12841)
- [Fixed] bug: After deleting pipeline notifications, they could still be viewed in code mode [Link](http://github.com/TencentBlueKing/bk-ci/issues/12788)
- [Fixed] bug: The `manualCommand` field was lost for the run plugin in code mode [Link](http://github.com/TencentBlueKing/bk-ci/issues/12789)
- [Fixed] bug: Matrix-split review based on the number of reviewers caused errors when clicking approve in the manual review plugin [Link](http://github.com/TencentBlueKing/bk-ci/issues/12783)
- [Fixed] bug: When a pipeline job timed out, the plugin that failed at that time was not written to the `BK_CI_BUILD_FAIL_TASKS` variable [Link](http://github.com/TencentBlueKing/bk-ci/issues/12741)
- [Fixed] bug: After retrying the manual review plugin, variable values referenced in notification content still used the previous execution's values [Link](http://github.com/TencentBlueKing/bk-ci/issues/12723)

##### Repository
- [Fixed] bug: Compatible with 400 and 404 error codes when retrieving repository directory lists [Link](http://github.com/TencentBlueKing/bk-ci/issues/12853)

##### Dispatch
- [Fixed] bugfix: Remove the specified workspace for third-party build machine containers [Link](http://github.com/TencentBlueKing/bk-ci/issues/12814)

##### Others
- [Fixed] bug: Super administrator permission verification bug [Link](http://github.com/TencentBlueKing/bk-ci/issues/12849)
- [Fixed] bugfix: The pipeline view API could not return favorited pipelines and pipelines created by the current user [Link](http://github.com/TencentBlueKing/bk-ci/issues/12817)
- [Fixed] bug: APK packages uploaded in chunks could not be downloaded from Experience [Link](http://github.com/TencentBlueKing/bk-ci/issues/12821)
