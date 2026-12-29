/*
 * The MIT License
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
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package org.tap4j.plugin.model;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import hudson.model.Run;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.tap4j.model.TestSet;
import org.tap4j.parser.Tap13Parser;
import org.tap4j.plugin.TapResult;

/**
 * Tests for {@link TapStreamResult}.
 */
public class TapStreamResultTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /**
     * The total duration must use the same unit as the duration of each test.
     */
    @Test
    public void testTotalDurationIsInSeconds() {
        final Run<?, ?> build = mock(Run.class);
        when(build.getRootDir()).thenReturn(folder.getRoot());

        final String tap = String.join("\n",
                "1..3",
                "ok 1 - first",
                "  ---",
                "  duration_ms: 8",
                "  ...",
                "ok 2 - second",
                "  ---",
                "  duration_ms: 10",
                "  ...",
                "ok 3 - without duration");
        final TestSet testSet = new Tap13Parser(true).parseTapStream(tap);
        final TapResult tapResult =
                new TapResult("TAP Test Results", build, List.of(new TestSetMap("result.tap", testSet)), false, false, false);
        tapResult.tally();
        final TapStreamResult result = new TapStreamResult(build, tapResult, null);

        float sum = 0;
        for (hudson.tasks.test.TestResult child : result.getChildren()) {
            sum += child.getDuration();
        }
        assertEquals(0.018f, sum, 0.0001f);
        assertEquals(0.018f, result.getDuration(), 0.0001f);
        assertEquals("18 ms", result.getDurationString());
    }
}
