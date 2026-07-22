package com.mytraining.bookmark.domain.workflows;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import akka.javasdk.workflow.Workflow;

class BookmarkCreationWorkflowDefinitionTest {

  @Test
  void keepsDurableStepNamesAndRecoveryRulesStable() {
    var definition = new BookmarkCreationWorkflow(null).definition();

    assertThat(definition.getSteps())
        .extracting(Workflow.Step::name)
        .containsExactly(
            BookmarkCreationWorkflow.RESERVE_URL,
            BookmarkCreationWorkflow.SAVE_BOOKMARK,
            BookmarkCreationWorkflow.CONFIRM_URL,
            BookmarkCreationWorkflow.BEGIN_COMPENSATION,
            BookmarkCreationWorkflow.COMPENSATE,
            BookmarkCreationWorkflow.COMPENSATION_FAILED);

    assertRecovery(definition, BookmarkCreationWorkflow.RESERVE_URL,
        BookmarkCreationWorkflow.BEGIN_COMPENSATION);
    assertRecovery(definition, BookmarkCreationWorkflow.SAVE_BOOKMARK,
        BookmarkCreationWorkflow.BEGIN_COMPENSATION);
    assertRecovery(definition, BookmarkCreationWorkflow.CONFIRM_URL,
        BookmarkCreationWorkflow.BEGIN_COMPENSATION);
    assertRecovery(definition, BookmarkCreationWorkflow.COMPENSATE,
        BookmarkCreationWorkflow.COMPENSATION_FAILED);

    assertThat(definition.getWorkflowTimeout()).hasValue(java.time.Duration.ofMinutes(1));
    assertThat(definition.getStepTimeout()).hasValue(java.time.Duration.ofSeconds(10));
    assertThat(definition.getFailoverStepName())
        .hasValue(BookmarkCreationWorkflow.COMPENSATE);
    assertThat(definition.getFailoverMaxRetries().orElseThrow().getMaxRetries())
        .isEqualTo(2);
  }

  private static void assertRecovery(
      Workflow.WorkflowDef<?> definition,
      String stepName,
      String failoverStep) {
    var config = definition.getStepConfigs().stream()
        .filter(candidate -> candidate.stepName.equals(stepName))
        .findFirst()
        .orElseThrow();
    var recovery = config.recoverStrategy.orElseThrow();

    assertThat(recovery.maxRetries).isEqualTo(2);
    assertThat(recovery.failoverStepName).isEqualTo(failoverStep);
  }
}
