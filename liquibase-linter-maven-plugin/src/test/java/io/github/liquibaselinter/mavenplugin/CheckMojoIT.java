package io.github.liquibaselinter.mavenplugin;

import static com.soebes.itf.extension.assertj.MavenExecutionResultAssert.assertThat;

import com.soebes.itf.jupiter.extension.MavenGoal;
import com.soebes.itf.jupiter.extension.MavenJupiterExtension;
import com.soebes.itf.jupiter.extension.MavenRepository;
import com.soebes.itf.jupiter.extension.MavenTest;
import com.soebes.itf.jupiter.extension.SystemProperty;
import com.soebes.itf.jupiter.maven.MavenExecutionResult;

@MavenJupiterExtension
@MavenRepository
class CheckMojoIT {

    @MavenTest
    @MavenGoal("test")
    void detect_lint_issue_with_configuration_using_relative_path(MavenExecutionResult result) {
        assertThatLintIssueIsDetectedAndReported(result, "src/main/resources/config/liquibase/master.xml");
    }

    @MavenTest
    @MavenGoal("test")
    void detect_lint_issue_with_configuration_using_absolute_path(MavenExecutionResult result) {
        assertThatLintIssueIsDetectedAndReported(result, "src/main/resources/config/liquibase/master.xml");
    }

    @MavenTest
    @MavenGoal("test")
    void detect_lint_issue_with_configuration_using_jsonc(MavenExecutionResult result) {
        assertThatLintIssueIsDetectedAndReported(result, "src/main/resources/config/liquibase/master.xml");
    }

    @MavenTest
    @MavenGoal("test")
    void detect_lint_issue_with_default_configuration_file(MavenExecutionResult result) {
        assertThatLintIssueIsDetectedAndReported(result, "src/main/resources/config/liquibase/master.xml");
    }

    @MavenTest
    @MavenGoal("test")
    void detect_and_parse_all_changelogs(MavenExecutionResult result) {
        assertThatLintIssueIsDetectedAndReported(result, "config/liquibase/changelog/002_create_index_example.xml");
    }

    @MavenTest
    @MavenGoal("test")
    void detect_lint_issue_in_changeset_restricted_to_another_dbms(MavenExecutionResult result) {
        assertThatLintIssueIsDetectedAndReported(result, "src/main/resources/config/liquibase/master.xml");
    }

    @MavenTest
    @MavenGoal("test")
    void skip_lint_with_configuration(MavenExecutionResult result) {
        assertThatLintIsSkipped(result);
    }

    @MavenTest
    @MavenGoal("test")
    @SystemProperty(value = "liquibase-linter.skip", content = "true")
    void skip_lint_with_user_property(MavenExecutionResult result) {
        assertThatLintIsSkipped(result);
    }

    private static void assertThatLintIsSkipped(MavenExecutionResult result) {
        assertThat(result).isSuccessful();
        assertThat(result).out().info().contains("Skipping liquibase-linter check");
        assertThat(result)
            .out()
            .plain()
            .noneMatch(line -> line.contains("violation(s) found"));
    }

    private static void assertThatLintIssueIsDetectedAndReported(MavenExecutionResult result, String faultyChangelog) {
        assertThat(result).isFailure();

        assertThat(result)
            .out()
            .plain()
            .containsSequence(
                "[ERROR] 1 violation(s) found",
                "[ERROR] " + faultyChangelog,
                "[ERROR] \tchangeSet '2'",
                "[ERROR] \t\t'index-name': Index names must be the table name, suffixed with 'IX' and a two-digit number, e.g. FOO_IX01"
            );

        assertThat(result).err().plain().isEmpty();
    }
}
