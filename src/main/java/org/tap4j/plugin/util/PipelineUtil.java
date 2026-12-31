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
package org.tap4j.plugin.util;

import edu.umd.cs.findbugs.annotations.CheckForNull;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import org.jenkinsci.plugins.workflow.actions.WarningAction;
import org.jenkinsci.plugins.workflow.flow.FlowExecution;
import org.jenkinsci.plugins.workflow.flow.FlowExecutionOwner;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepExecution;

import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Pipeline utility methods.
 *
 * @since 2.5.1
 */
public final class PipelineUtil {

    private static final Logger LOGGER = Logger.getLogger(PipelineUtil.class.getName());

    private static final long TIMEOUT_SECONDS = 30;

    private PipelineUtil() {
        super();
    }

    /**
     * Adds a warning to the Pipeline step that is using the given listener, so that the stage of the step is shown
     * with the result, and not only the build. Does nothing if the build is not a Pipeline build.
     *
     * @param run      build
     * @param listener listener that was given to the build step
     * @param result   result for the stage
     * @param message  reason of the result
     * @throws InterruptedException if the build is interrupted
     */
    public static void addWarning(@NonNull Run<?, ?> run, @NonNull TaskListener listener, @NonNull Result result,
                                  @NonNull String message) throws InterruptedException {
        try {
            final FlowNode node = findNode(run, listener);
            if (node != null) {
                node.addOrReplaceAction(new WarningAction(result).withMessage(message));
            }
        } catch (IOException | ExecutionException | TimeoutException e) {
            // The result of the build is set anyway.
            LOGGER.log(Level.WARNING, "Failed to set the result of the stage in " + run, e);
        }
    }

    /**
     * A {@code SimpleBuildStep} is not told which step of the Pipeline runs it. There may be more than one running, in
     * parallel branches, but each of them has its own listener.
     */
    @CheckForNull
    private static FlowNode findNode(Run<?, ?> run, TaskListener listener)
        throws IOException, InterruptedException, ExecutionException, TimeoutException {
        if (!(run instanceof FlowExecutionOwner.Executable)) {
            return null;
        }
        final FlowExecutionOwner owner = ((FlowExecutionOwner.Executable) run).asFlowExecutionOwner();
        final FlowExecution execution = owner == null ? null : owner.getOrNull();
        if (execution == null) {
            return null;
        }
        for (StepExecution step : execution.getCurrentExecutions(true).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            final StepContext context = step.getContext();
            if (context.get(TaskListener.class) == listener) {
                return context.get(FlowNode.class);
            }
        }
        return null;
    }
}
