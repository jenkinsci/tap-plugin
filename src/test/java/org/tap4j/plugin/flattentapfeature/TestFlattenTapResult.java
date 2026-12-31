package org.tap4j.plugin.flattentapfeature;

import hudson.Launcher;
import hudson.model.AbstractBuild;
import hudson.model.BuildListener;
import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import hudson.model.Result;
import org.junit.Rule;
import org.junit.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.TestBuilder;
import org.tap4j.model.TestResult;
import org.tap4j.model.TestSet;
import org.tap4j.plugin.TapPublisher;
import org.tap4j.plugin.TapResult;
import org.tap4j.plugin.TapTestResultAction;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * Tests for flatten TAP result configuration option.
 *
 * @author Jakub Podlesak
 */
public class TestFlattenTapResult {

    @Rule
    public JenkinsRule jenkins = new JenkinsRule();

    @Test
    public void testMixedLevels() throws IOException, InterruptedException, ExecutionException {

        final String tap = """
            1..2
              1..3
              ok 1 1.1
              ok 2 1.2
              ok 3 1.3
            ok 1 1
            ok 2 2
            """;

        _test(tap, 4, null, false);
    }

    @Test
    public void testStripFirstLevel() throws IOException, InterruptedException, ExecutionException {

        final String tap = """
            1..2
              1..2
              ok 1 .1
              ok 2 .2
            ok 1 1
              1..3
              ok 1 .1
              ok 2 .2
              ok 3 .3
            ok 2 2
            """;

        _test(tap, 5, new String[]{
            "1.1", "1.2",
            "2.1", "2.2", "2.3"}, false);
    }

    @Test
    public void testStripSecondLevel() throws IOException, InterruptedException, ExecutionException {

        final String tap =
            """
                1..1
                  1..2
                    1..4
                    ok 1 .1
                    ok 2 .2
                    ok 3 .3
                    ok 4 .4
                  ok 1 .1
                    1..3
                    ok 1 .1
                    ok 2 .2
                    ok 3 .3
                  ok 2 .2
                ok 1 1
                """;

        TapResult testResult = _test(tap, 7,
            new String[]{
                "1.1.1", "1.1.2", "1.1.3", "1.1.4",
                "1.2.1", "1.2.2", "1.2.3"}, false);

        // the number of tests matches the plan
        assertNotNull(testResult.getOwner());
        assertEquals(Result.SUCCESS, testResult.getOwner().getResult());
    }

    @Test
    public void testStripSecondLevelIncompleteResult1() throws IOException, InterruptedException, ExecutionException {

        final String tap =
            """
                1..1
                  1..2
                    1..4
                    ok 1 .1
                    ok 2 .2
                    ok 3 .3
                  ok 1 .1
                    1..3
                    ok 1 .1
                    ok 2 .2
                    ok 3 .3
                  ok 2 .2
                ok 1 1
                """;

        _test(tap, 7,
            new String[]{
                "1.1.1", "1.1.2", "1.1.3", "1.1 failed: 1 subtest(s) missing",
                "1.2.1", "1.2.2", "1.2.3"}, true);
    }

    @Test
    public void testStripSecondLevelIncompleteResult2() throws IOException, InterruptedException, ExecutionException {
        final String tap2 =
            """
                1..1
                  1..2
                    1..4
                    ok 1 .1
                    ok 2 .2
                    ok 3 .3
                  ok 1 .1
                    1..3
                    ok 1 .1
                  ok 2 .2
                ok 1 1
                """;

        _test(tap2, 6,
            new String[]{
                "1.1.1", "1.1.2", "1.1.3", "1.1 failed: 1 subtest(s) missing",
                "1.2.1", "1.2 failed: 2 subtest(s) missing"}, true);
    }

    @Test
    public void testARealTapOuptut() throws Exception {
        final InputStream resourceAsStream = TestFlattenTapResult.class.getResourceAsStream("/org/tap4j/plugin/tap-master-files/subtest-sample.tap");
        assertNotNull(resourceAsStream);
        final String tap = _is2String(resourceAsStream);
        _test(tap, 48, null, true);
    }

    @Issue("JENKINS-40944")
    @Test
    public void testBailOutIsKept() throws IOException, InterruptedException, ExecutionException {
        final String tap =
            """
                1..2
                  1..2
                  ok 1 .1
                  ok 2 .2
                ok 1 1
                Bail out! error
                """;

        TapResult testResult = _test(tap, 2, new String[]{"1.1", "1.2"}, false);

        assertEquals(1, testResult.getBailOuts());
        // the second top level test is missing
        assertNotNull(testResult.getOwner());
        assertEquals(Result.UNSTABLE, testResult.getOwner().getResult());
    }

    @Issue("JENKINS-40944")
    @Test
    public void testBailOutOfSubtestIsKept() throws IOException, InterruptedException, ExecutionException {
        final String tap =
            """
                1..1
                  1..2
                  ok 1 .1
                  ok 2 .2
                  Bail out! error
                ok 1 1
                """;

        TapResult testResult = _test(tap, 2, new String[]{"1.1", "1.2"}, false);

        assertEquals(1, testResult.getBailOuts());
    }

    private String _is2String(InputStream is) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int length;
        while ((length = is.read(buffer)) != -1) {
            result.write(buffer, 0, length);
        }
        return result.toString(StandardCharsets.UTF_8);
    }

    private TapResult _test(final String tap, int expectedTotal, String[] expectedDescriptions, boolean printDescriptions) throws IOException, InterruptedException, ExecutionException {
        FreeStyleProject project = jenkins.createProject(FreeStyleProject.class, "flatten-the-file");

        project.getBuildersList().add(new TestBuilder() {
            @Override
            public boolean perform(AbstractBuild<?, ?> build, Launcher arg1,
                                   BuildListener arg2) throws InterruptedException, IOException {
                Objects.requireNonNull(build.getWorkspace()).child("result.tap").write(tap, "UTF-8");
                return true;
            }
        });

        TapPublisher publisher = new TapPublisher(
            "result.tap", // test results
            true,  // failIfNoResults
            true,  // failedTestsMarkBuildAsFailure
            false, // outputTapToConsole
            true,  // enableSubtests
            false, // discardOldReports
            true,  // todoIsFailure
            true,  // includeCommentDiagnostics
            true,  // validateNumberOfTests
            true,  // planRequired
            false, // verbose
            true,  // showOnlyFailures
            false, // stripSingleParents
            true, // flattenTapResult
            false, //skipIfBuildNotOk
            false);

        project.getPublishersList().add(publisher);
        project.save();
        FreeStyleBuild build = project.scheduleBuild2(0).get();

        TapTestResultAction action = build.getAction(TapTestResultAction.class);
        TapResult testResult = action.getTapResult();

        assertEquals(expectedTotal, testResult.getTotal());

        final TestSet testSet = testResult.getTestSets().get(0).getTestSet();
        int testIndex = 0;
        for (TestResult result : testSet.getTestResults()) {

            final String description = result.getDescription();
            final int testNumber = result.getTestNumber();

            int expectedTestNumber = testIndex + 1;

            if (printDescriptions) {
                System.out.printf("%d: %s\n", testNumber, description);
            }

            assertEquals(expectedTestNumber, testNumber);

            if (expectedDescriptions != null) {
                assertEquals(expectedDescriptions[testIndex], description);
            }


            testIndex++;
        }

        return testResult;
    }
}
