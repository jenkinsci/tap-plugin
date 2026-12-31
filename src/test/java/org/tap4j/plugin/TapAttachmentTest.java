package org.tap4j.plugin;

import hudson.FilePath;
import hudson.Launcher;
import hudson.model.AbstractBuild;
import hudson.model.BuildListener;
import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import org.htmlunit.html.HtmlPage;
import org.junit.Rule;
import org.junit.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.TestBuilder;

import java.io.IOException;

import static org.junit.Assert.assertEquals;

/**
 * Tests for the download of attachments.
 */
@Issue("JENKINS-72802")
public class TapAttachmentTest {

    private static final String TAP =
        "TAP version 13\n" +
        "1..1\n" +
        "not ok 1 toto\n" +
        "  ---\n" +
        "  extensions:\n" +
        "   Files:\n" +
        "    out_1.txt:\n" +
        "     File-Size: 6\n" +
        "     File-Name: out_1.txt\n" +
        "     File-Type: text/plain\n" +
        "     File-Content: aGVsbG8K\n" +
        "  ...\n";

    @Rule
    public JenkinsRule jenkins = new JenkinsRule();

    @Test
    public void testReportInWorkspaceRoot() throws Exception {
        assertEquals("hello", clickAttachment(build("results.tap")));
    }

    @Test
    public void testReportInSubfolder() throws Exception {
        assertEquals("hello", clickAttachment(build("folder/sub/results.tap")));
    }

    @Test
    public void testFileOutsideOfReportsIsNotRead() throws Exception {
        FreeStyleBuild build = build("folder/results.tap");
        new FilePath(build.getRootDir()).child("other.tap").write(TAP, "UTF-8");

        assertEquals("Couldn't read FilePath.", download(build, "../other.tap"));
        assertEquals("Couldn't read FilePath.", download(build, "folder/../../other.tap"));
        assertEquals("Couldn't read FilePath.", download(build, build.getRootDir() + "/other.tap"));
    }

    private FreeStyleBuild build(final String report) throws Exception {
        FreeStyleProject project = jenkins.createFreeStyleProject();
        project.getBuildersList().add(new TestBuilder() {
            @Override
            public boolean perform(AbstractBuild<?, ?> build, Launcher launcher, BuildListener listener)
                throws InterruptedException, IOException {
                build.getWorkspace().child(report).write(TAP, "UTF-8");
                return true;
            }
        });
        project.getPublishersList().add(new TapPublisher(
            "**/*.tap", // test results
            true,  // failIfNoResults
            false, // failedTestsMarkBuildAsFailure
            false, // outputTapToConsole
            true,  // enableSubtests
            false, // discardOldReports
            true,  // todoIsFailure
            true,  // includeCommentDiagnostics
            true,  // validateNumberOfTests
            true,  // planRequired
            false, // verbose
            false, // showOnlyFailures
            false, // stripSingleParents
            false, // flattenTapResult
            false, // removeYamlIfCorrupted
            false)); // skipIfBuildNotOk
        return project.scheduleBuild2(0).get();
    }

    private String clickAttachment(FreeStyleBuild build) throws Exception {
        try (JenkinsRule.WebClient wc = jenkins.createWebClient()) {
            HtmlPage page = wc.getPage(build, "tapResults/");
            return page.getAnchorByText("out_1.txt").click().getWebResponse().getContentAsString().trim();
        }
    }

    private String download(FreeStyleBuild build, String report) throws Exception {
        try (JenkinsRule.WebClient wc = jenkins.createWebClient()) {
            return wc.goTo(build.getUrl() + "tapResults/downloadAttachment?f=" + report + "&key=out_1.txt", null)
                .getWebResponse().getContentAsString().trim();
        }
    }
}
