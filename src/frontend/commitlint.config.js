// 规则与仓库根目录 CONTRIBUTING.md 的「GIT提交规范」保持一致：标记: 提交的概要注释 issue #123
module.exports = {
    'rules': {
        'type-empty': [2, 'never'],
        'type-enum': [2, 'always', ['feature', 'feat', 'bug', 'fix', 'bugfix', 'refactor', 'perf', 'test', 'docs', 'info', 'format', 'merge', 'depend', 'chore', 'del']],
        'subject-empty': [2, 'never'],
        'subject-valid': [2, 'always']
    },
    'plugins': [
        {
            'rules': {
                'subject-valid': function ({ subject }) {
                    return [
                        /^[\s\S]+?\s((issue\s+)?#\d+|--(story|bug|task)=\d+)$/i.test(subject || ''),
                        'commit-msg should end with (issue #{issueId}), (#{issueId}) or (--[story|bug|task]={Id})'
                    ]
                }
            }
        }
    ]
}
