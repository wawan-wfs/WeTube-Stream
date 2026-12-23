# Agent skills

Third-party skills for coding agents working on this repository. Each folder keeps its source's license.

| Folder(s) | Source | Commit | License |
|---|---|---|---|
| unslop-anything | github.com/erkamyaman/unslop-anything | 048f9c5c2d09 | MIT |
| brainstorming, diagnosing-superpowers, dispatching-parallel-agents, executing-plans, finishing-a-development-branch, receiving-code-review, requesting-code-review, subagent-driven-development, systematic-debugging, test-driven-development, using-git-worktrees, using-superpowers, verification-before-completion, writing-plans, writing-skills | github.com/obra/superpowers | 522986dabe61 | MIT |
| ui-ux-pro-max | github.com/nextlevelbuilder/ui-ux-pro-max-skill | d18aea91eae0 | MIT |
| apple-design | github.com/dickwu/apple-design-skill (plugin variant, without Apple's guideline pages) | c17a42f60d70 | MIT, see NOTICE.md |
| mobile-app-ui-design | github.com/ceorkm/mobile-app-ui-design | 0ad61f025fc6 | MIT as stated in its README (no LICENSE file upstream) |

The upstream hooks and installers are not included.

Local change: `brainstorming/scripts/server.cjs` never loads the remote logo, which sent the version number to its host.
