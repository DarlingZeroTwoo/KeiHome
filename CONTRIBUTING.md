# Contributing to KeiHome

Focused pull requests for translations, corrections, and app improvements are
welcome. Explain the affected behavior, keep unrelated changes separate, and
include the checks relevant to the change.

Start with the [project structure guide](docs/project-structure.md) to find the
code or build convention that owns the behavior.

For language contributions, start with the [localization guide](docs/localization.md).
It covers the English fallback, feature resource files, partial new languages,
App language registration, fixed source identities, and a Python-only audit:

```sh
python3 scripts/checks.py i18n --run
```

Use the [OEM terminology reference](docs/oem-localization-reference.md) when a
label refers to a system destination. Include the language, affected page, and
OEM/OS version when reporting a translation issue. Preserve canonical source
links and attribution; contribute original translations rather than copied
OEM resources.

For code changes, see the [testing guide](docs/testing.md) and choose the
smallest relevant check group with `python3 scripts/checks.py --list`. The
checks runner previews commands unless `--run` is passed. Include the actual
validation performed and any remaining limitation in the pull request.

Pull requests use the repository template to keep scope, localization,
verification, visual checks, and compatibility notes visible to reviewers.
Every pull request runs separate wrapper, resource, `build-logic`, JVM, and
Debug lint/build jobs. Pushes to `main` run the same gates and then publish
Debug and Release APK artifacts for maintainers to inspect. The workflow needs
read access to the public MIUIX GitHub Packages snapshot repository so
dependency resolution matches local builds.

## Codex guidance

Keep project-wide requirements in [AGENTS.md](AGENTS.md) and recurring device
workflows in the [device-validation skill](.agents/skills/keihome-device-validation/SKILL.md).
For a task, describe the intended behavior and how it will be reviewed. Attach
the affected screen and state when appearance matters. Give complex work clear
completion criteria and room to investigate competing explanations.

Use GPT‑6.3 Astra Light (`low`) for routine work. For cross-system
investigations, raise effort on the same model as needed. Use Persistent
mode only for an explicitly
scoped, multi-stage task with clear stop conditions; it does not authorize
device or release actions.

When revising agent guidance, remove one broad instruction at a time. Compare
the same task, inputs, tools, model, and reasoning effort; keep the icon and
Phone/Pad acceptance contracts unchanged. For example, use the same exact
icon pack and compare preview, publication, and visible behavior as separate
gates. Do not count a source-only comparison as a device pass.

See the [GPT-6.3 Astra announcement](https://openai.com/index/introducing-gpt-6-3-astra/)
and [migration guide](https://developers.openai.com/api/docs/guides/latest-model?model=gpt-6.3-astra).
