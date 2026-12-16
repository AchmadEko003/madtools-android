---
description: Project rules for MadTools Android UI/component consistency and keeping the madtools-dev skill up to date.
---

# MadTools Android Workspace Rules

1. **Follow `madtools-dev`:** Before modifying UI screens, components, theme tokens, navigation, or PDF preview behavior, read `.agent/skills/madtools-dev/SKILL.md`.
2. **Keep `.agent/skills/madtools-dev/SKILL.md` in sync:** Whenever you change any UI style, color token, component layout, navigation pattern, PDF preview/card behavior, or build/deploy workflow, you MUST update `.agent/skills/madtools-dev/SKILL.md` in the same task to reflect the new source of truth.
3. **Preserve 100% Offline Invariant:** Never add `INTERNET` or `ACCESS_NETWORK_STATE` permissions to `AndroidManifest.xml`.
