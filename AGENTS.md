# AGENTS.md

Guidance for coding agents working in this repository.

## Project overview

Liquibase Linter checks Liquibase changelogs against configurable rules. This repository contains the lint engine, the
Liquibase/Maven/Gradle integrations, a Docusaurus documentation website, and standalone example projects.

## Toolchain

- **Java 17**: Maven compiles with `release=17`; CI uses Temurin 17 on Linux, Windows, and ARM.
- **Maven**: the root `pom.xml` defines the reactor. There is no Maven wrapper.
- **Gradle**: `liquibase-linter-gradle-plugin/` has its own wrapper (currently 9.9.4). The plugin supports Gradle 8.8+.
- **Node.js and pnpm**: CI uses Node LTS; the pnpm version is pinned by `packageManager` in `package.json` and can be
  invoked through Corepack.
- **Tests**: JUnit Jupiter, AssertJ, Mockito, Cucumber, ApprovalTests, Maven ITF, and Gradle TestKit.
- **Website**: Docusaurus 3 and React 19; see `website/package.json` for exact versions.

Treat the POMs, `liquibase-linter-gradle-plugin/gradle/libs.versions.toml`, and package manifests as the sources of
truth for dependency versions.

## Modules

| Path                              | Responsibility                                                                                                       |
| --------------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| `liquibase-linter-core/`          | Lint pipeline, JSON/JSONC configuration, rules, and reporters. Also produces a test JAR reused by other modules.     |
| `liquibase-parser-extension/`     | A `ChangeLogParser` service that delegates parsing to another parser, then lints the root changelog.                 |
| `liquibase-linter-maven-plugin/`  | The thread-safe Maven `check` goal, implemented by `CheckMojo` and bound by default to the `test` phase.             |
| `liquibase-linter-gradle-plugin/` | The `io.github.liquibase-linter` Gradle plugin and its `liquibaseLinterCheck` task. Built by Gradle, not by its POM. |
| `website/`                        | Docusaurus documentation, rule/reference pages, and site configuration.                                              |
| `examples/`                       | Standalone Maven/Gradle examples; these are not modules of the root reactor.                                         |

The Gradle module's `pom.xml` only adapts it to the Maven reactor under the artifact ID
`liquibase-linter-gradle-plugin-build`. It stages the core artifacts in `target/staging-repository`, then runs Gradle
with `-PlinterRepository=...`. A standalone Gradle build resolves core from Maven local instead.

## Architecture

The integration entry points are:

- `liquibase-parser-extension/.../LintAwareChangeLogParser.java`
- `liquibase-linter-maven-plugin/.../CheckMojo.java`
- `liquibase-linter-gradle-plugin/.../internal/LintChangeLogAction.java`

The core pipeline is:

```text
Liquibase DatabaseChangeLog
  -> ChangeLogLinter
  -> RuleRunner
  -> ChangeLogRule / ChangeSetRule / ChangeRule implementations
  -> Reporter implementations
  -> ChangeLogLintingException when errors remain
```

Important design constraints:

- Most rules and reporter factories are discovered with `ServiceLoader`; core rule classes use `@AutoService`.
  `file-not-included` is instead special-cased in `ChangeLogLinter`.
- `Config` and `RuleConfig` model `lqlint.json`/`lqlint.jsonc`, including imports, multiple configurations per rule,
  reporting, fail-fast, ignore patterns, and `enable-after-changelog`/`enable-after-changeset`.
- Conditions and dynamic values use **Commons JEXL**, through `config/Expression.java`, not Spring EL.
- Changeset comments support `lql-ignore` and `lql-ignore:rule-name`.
- Maven and Gradle parse without a database so Liquibase does not discard changesets intended for another `dbms`.
- The Gradle plugin runs the linter through the Worker API with an isolated classloader. Core and Liquibase are
  `compileOnly`; preserve this isolation to avoid conflicts with other plugins in a user's build.
- Fail-fast stops at the first rule violation. Otherwise rule violations are accumulated and reported before being
  raised together; some checks, such as `file-not-included`, can raise earlier before reporters run.

## Build, test, and lint commands

Run these from the repository root unless a section says otherwise.

### Full validation

```bash
pnpm install --frozen-lockfile --filter .
pnpm run prettier:check
mvn --no-transfer-progress --batch-mode clean verify
```

`mvn clean verify` is the canonical Java build. It runs Surefire and Failsafe tests, PMD, JaCoCo checks, and the
Gradle plugin build including its functional tests. The root Maven `generate-resources` phase also runs
`corepack pnpm install --frozen-lockfile`; the Prettier check remains a separate CI step.

Do not treat `mvn test` as final validation: it omits Failsafe tests such as `CheckMojoIT`, the PMD `check` goal,
JaCoCo coverage enforcement, and Gradle functional tests.

### Focused Maven runs

```bash
# Core tests
mvn test -pl liquibase-linter-core

# One test class or method
mvn test -pl liquibase-linter-core -Dtest=ColumnNameRuleTest
mvn test -pl liquibase-linter-core '-Dtest=ColumnNameRuleTest#columnNameNameMustFollowPattern'

# Integration modules and their reactor dependencies
mvn verify -pl liquibase-parser-extension -am
mvn verify -pl liquibase-linter-maven-plugin -am
mvn verify -pl liquibase-linter-gradle-plugin -am
```

Use `verify` for these focused reactor runs. The parser extension and Maven plugin consume core's packaged test JAR;
`CheckMojoIT` also requires Failsafe's `integration-test`/`verify` phases, and the Gradle adapter runs the Gradle
`build` during `package`.

Useful reactor switches:

- `-DskipTests` makes the Gradle adapter run `assemble` instead of `build`.
- `-Dgradle.skip=true` skips the Gradle build entirely; compatibility CI uses this when overriding
  `liquibase.version`.

### Standalone Gradle plugin build

```bash
mvn install -pl liquibase-linter-core -am -DskipTests
cd liquibase-linter-gradle-plugin
./gradlew build
./gradlew functionalTest --tests '*classpath*'
```

The initial Maven install is required because a standalone Gradle build resolves `liquibase-linter-core` from Maven
local. `check` depends on `functionalTest`; unit tests use `ProjectBuilder`, while functional tests use TestKit.

### Formatting and static analysis

```bash
pnpm run prettier:check
pnpm run prettier:format
```

Prettier handles Java, XML, JSON/JSONC, YAML, Gherkin, Markdown, and package manifests using the plugins in
`.prettierrc`. PMD runs during Maven `verify` with `pmd-rules.xml`; its violations fail the build.

JaCoCo runs during core `verify` and requires at least **80% line coverage and 80% branch coverage at bundle level**.
Add tests for new branches instead of lowering these limits.

### Website

From `website/`:

```bash
pnpm install --frozen-lockfile
pnpm start
pnpm build
```

`pnpm start` runs the development server; `pnpm build` writes the static site to `website/build/`. The website has no
separate test script; use the root Prettier check and the production build.

## Test conventions

- **Core unit tests**: `liquibase-linter-core/src/test/java/`; rule tests commonly use the fluent `ChangeRuleAssert`.
- **Core behavior tests**: Cucumber features in `src/test/features/change-rules/`, `changeset-rules/`, and
  `changelog-rules/`, run by `CucumberTest` with glue in `LiquibaseLinterSteps`.
- **Approval tests**: reporter output fixtures are committed under `src/test/resources/`; review received/approved
  differences intentionally.
- **Maven plugin**: `CheckMojoIT` launches real Maven builds using fixtures in `src/test/resources-its/`.
- **Gradle plugin**: unit tests are in `src/test/java/`; TestKit and compatibility tests are in
  `src/functionalTest/java/`. Reuse `TestProject` for functional-test build setup.
- Preserve the Gradle functional coverage for configuration cache, isolated projects, build cache, up-to-date checks,
  and the default compatibility versions (currently Gradle 8.8 and 8.14.7 in addition to the build's own version).

### Adding a core rule

1. Implement `ChangeRule`, `ChangeSetRule`, or `ChangeLogRule` under `liquibase-linter-core/.../rules/core/`.
2. Register it with `@AutoService` and expose a stable kebab-case rule name.
3. Reuse `LintRuleChecker` and `LintRuleViolationGenerator` for common pattern, length, and message behavior.
4. Add focused unit tests and a Cucumber feature in the directory matching the rule level.
5. For a user-facing rule, add its page under `website/docs/rules/` and register it in `website/sidebars.json`.
6. Run the focused tests, then the full Maven and Prettier validation above.

## Coding and repository conventions

- Prettier uses a 120-column width, single quotes, two-space indentation by default, and four spaces for Java.
  `.editorconfig` requires UTF-8, spaces, and final newlines. `.gitattributes` normalizes text files to LF, except
  `.cmd` and `.bat` files, which use CRLF.
- Husky runs `lint-staged` on pre-commit. It formats staged Markdown, JSON, YAML (`.yml` and `.yaml`), Java, and
  XML with Prettier.
- Follow the existing module's style. Core configuration favors immutable objects and builders; Java 17 records and
  pattern matching are already used where they simplify the code.
- Keep the Gradle public API in `io.github.liquibaselinter.gradle` and implementation details in `.internal`. Use lazy
  Gradle properties, task input/output annotations, and Javadoc on public API. Compilation uses `-Werror`, and
  `validatePlugins` fails on warnings.
- The root `pom.xml` is the version source of truth, including for the Gradle plugin. Do not bump module versions
  independently for ordinary changes.
- Releases, snapshot deployment, and plugin publication belong to the GitHub Actions workflows. Do not run `deploy`,
  `release:*`, or `publishPlugins` as part of normal local validation.
- `.github/workflows/build.yml` is the canonical CI reference: Prettier, the full reactor on multiple operating
  systems, the website build, and Liquibase compatibility runs.
