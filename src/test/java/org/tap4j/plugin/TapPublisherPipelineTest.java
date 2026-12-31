/*
 * The MIT License
 *
 * Copyright (c) 2010-2026 Bruno P. Kinoshita
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 */
package org.tap4j.plugin;

import hudson.model.Result;
import org.jenkinsci.plugins.workflow.actions.LabelAction;
import org.jenkinsci.plugins.workflow.actions.ThreadNameAction;
import org.jenkinsci.plugins.workflow.actions.WarningAction;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.graphanalysis.DepthFirstScanner;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.Rule;
import org.junit.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static org.junit.Assert.assertEquals;

public class TapPublisherPipelineTest {

    @Rule
    public JenkinsRule j = new JenkinsRule();

    @Test
    public void publishTapSymbolWorksWithValidTapFile() throws Exception {

        WorkflowJob job = j.createProject(WorkflowJob.class);

        job.setDefinition(new CpsFlowDefinition(
            """
                node {
                  writeFile file: 'test.log', text: '1..1\\nok 1 - Sample test\\n'
                  publishTap(testResults: 'test.log')
                }""",
            true
        ));

        WorkflowRun run = j.buildAndAssertSuccess(job);

        j.assertBuildStatus(Result.SUCCESS, run);
        j.assertLogContains("TAP Reports Processing: START", run);
        j.assertLogContains("TAP Reports Processing: FINISH", run);
    }

    @Issue("GH-183")
    @Test
    public void failedTestsMarkOnlyTheirStageAsUnstable() throws Exception {
        WorkflowRun run = build(Result.UNSTABLE,
            """
                node {
                  stage('passed') {
                    writeFile file: 'passed.tap', text: '1..1\\nok 1\\n'
                    step([$class: 'TapPublisher', testResults: 'passed.tap'])
                  }
                  stage('failed') {
                    writeFile file: 'failed.tap', text: '1..1\\nnot ok 1\\n'
                    step([$class: 'TapPublisher', testResults: 'failed.tap'])
                  }
                }""");

        assertEquals(Map.of("failed", "UNSTABLE: There are failed test cases"), getWarnings(run));
    }

    @Issue("GH-183")
    @Test
    public void failedTestsMarkStageAsFailedIfConfigured() throws Exception {
        WorkflowRun run = build(Result.FAILURE,
            """
                node {
                  stage('failed') {
                    writeFile file: 'failed.tap', text: '1..1\\nnot ok 1\\n'
                    publishTap(testResults: 'failed.tap', failedTestsMarkBuildAsFailure: true)
                  }
                }""");

        assertEquals(Map.of("failed", "FAILURE: There are failed test cases"), getWarnings(run));
    }

    @Issue("GH-183")
    @Test
    public void missingFilesMarkStageAsFailedIfConfigured() throws Exception {
        WorkflowRun run = build(Result.FAILURE,
            """
                node {
                  stage('missing') {
                    publishTap(testResults: 'missing.tap', failIfNoResults: true)
                  }
                }""");

        assertEquals(Map.of("missing", "FAILURE: Did not find any matching files"), getWarnings(run));
    }

    @Issue("GH-183")
    @Test
    public void missingTestsMarkStageAsUnstableIfConfigured() throws Exception {
        WorkflowRun run = build(Result.UNSTABLE,
            """
                node {
                  stage('incomplete') {
                    writeFile file: 'incomplete.tap', text: '1..2\\nok 1\\n'
                    publishTap(testResults: 'incomplete.tap', validateNumberOfTests: true)
                  }
                }""");

        assertEquals(Map.of("incomplete", "UNSTABLE: Not all test cases were executed according to the test set plan"),
            getWarnings(run));
    }

    @Issue("GH-183")
    @Test
    public void failedTestsMarkOnlyTheirParallelBranchAsUnstable() throws Exception {
        j.jenkins.setNumExecutors(3);
        WorkflowRun run = build(Result.UNSTABLE,
            """
                def branches = [:]
                ['a': 'ok', 'b': 'not ok', 'c': 'ok'].each { name, status ->
                  branches[name] = {
                    node {
                      writeFile file: "${name}.tap", text: "1..1\\n${status} 1\\n"
                      publishTap(testResults: "${name}.tap")
                    }
                  }
                }
                parallel branches""");

        assertEquals(Map.of("b", "UNSTABLE: There are failed test cases"), getWarnings(run));
    }

    private WorkflowRun build(Result result, String script) throws Exception {
        WorkflowJob job = j.createProject(WorkflowJob.class);
        job.setDefinition(new CpsFlowDefinition(script, true));
        return j.buildAndAssertStatus(result, job);
    }

    /**
     * @return result and message of the warnings by the name of the innermost stage or parallel branch
     */
    private static Map<String, String> getWarnings(WorkflowRun run) {
        Map<String, String> warnings = new HashMap<>();
        for (FlowNode node : new DepthFirstScanner().allNodes(run.getExecution())) {
            WarningAction warning = node.getPersistentAction(WarningAction.class);
            if (warning != null) {
                String name = node.getEnclosingBlocks().stream()
                    .map(TapPublisherPipelineTest::getStageOrBranchName)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse("");
                warnings.put(name, warning.getResult() + ": " + warning.getMessage());
            }
        }
        return warnings;
    }

    private static String getStageOrBranchName(FlowNode node) {
        ThreadNameAction branch = node.getPersistentAction(ThreadNameAction.class);
        if (branch != null) {
            return branch.getThreadName();
        }
        LabelAction stage = node.getPersistentAction(LabelAction.class);
        return stage == null ? null : stage.getDisplayName();
    }
}
