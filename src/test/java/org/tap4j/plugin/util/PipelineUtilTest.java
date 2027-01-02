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

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import org.jenkinsci.plugins.workflow.actions.WarningAction;
import org.jenkinsci.plugins.workflow.flow.FlowExecution;
import org.jenkinsci.plugins.workflow.flow.FlowExecutionOwner;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepExecution;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.LoggerRule;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests the cases that a running Pipeline does not get into. The others are in {@code TapPublisherPipelineTest}.
 */
@Issue("GH-183")
public class PipelineUtilTest {

    @Rule
    public LoggerRule logs = new LoggerRule().record(PipelineUtil.class, Level.WARNING).capture(10);

    private final Run<?, ?> run = mock(Run.class, withSettings().extraInterfaces(FlowExecutionOwner.Executable.class));
    private final FlowExecutionOwner owner = mock(FlowExecutionOwner.class);
    private final FlowExecution execution = mock(FlowExecution.class);
    private final StepContext context = mock(StepContext.class);
    private final FlowNode node = mock(FlowNode.class);
    private final TaskListener listener = mock(TaskListener.class);

    @Before
    public void setUp() throws Exception {
        final StepExecution step = mock(StepExecution.class);
        when(((FlowExecutionOwner.Executable) run).asFlowExecutionOwner()).thenReturn(owner);
        when(owner.getOrNull()).thenReturn(execution);
        when(execution.getCurrentExecutions(true)).thenReturn(Futures.immediateFuture(List.of(step)));
        when(step.getContext()).thenReturn(context);
        when(context.get(TaskListener.class)).thenReturn(listener);
        when(context.get(FlowNode.class)).thenReturn(node);
    }

    @Test
    public void addsWarningToTheStepOfTheListener() throws Exception {
        addWarning();

        final ArgumentCaptor<WarningAction> warning = ArgumentCaptor.forClass(WarningAction.class);
        verify(node).addOrReplaceAction(warning.capture());
        assertEquals(Result.UNSTABLE, warning.getValue().getResult());
        assertEquals("message", warning.getValue().getMessage());
        assertEquals(List.of(), logs.getMessages());
    }

    @Test
    public void doesNothingIfNoRunningStepHasTheListener() throws Exception {
        when(context.get(TaskListener.class)).thenReturn(mock(TaskListener.class));

        assertNoWarningAndNoError();
    }

    @Test
    public void doesNothingIfTheRunHasNoFlowExecutionOwner() throws Exception {
        when(((FlowExecutionOwner.Executable) run).asFlowExecutionOwner()).thenReturn(null);

        assertNoWarningAndNoError();
    }

    @Test
    public void doesNothingIfTheFlowExecutionIsNotAvailable() throws Exception {
        when(owner.getOrNull()).thenReturn(null);

        assertNoWarningAndNoError();
    }

    @Test
    public void logsFailureToReadTheContextOfTheStep() throws Exception {
        final IOException error = new IOException("no context");
        when(context.get(TaskListener.class)).thenThrow(error);

        addWarning();

        verify(node, never()).addOrReplaceAction(any());
        assertSame(error, getLoggedError());
    }

    @Test
    public void logsFailureToListTheRunningSteps() throws Exception {
        final IOException error = new IOException("no steps");
        when(execution.getCurrentExecutions(true)).thenReturn(Futures.immediateFailedFuture(error));

        addWarning();

        verify(node, never()).addOrReplaceAction(any());
        final Throwable logged = getLoggedError();
        assertEquals(ExecutionException.class, logged.getClass());
        assertSame(error, logged.getCause());
    }

    @Test
    public void logsTimeoutWhenListingTheRunningSteps() throws Exception {
        final TimeoutException error = new TimeoutException();
        failToListTheRunningSteps(error);

        addWarning();

        verify(node, never()).addOrReplaceAction(any());
        assertSame(error, getLoggedError());
    }

    @Test
    public void passesOnTheInterruptionOfTheBuild() throws Exception {
        final InterruptedException error = new InterruptedException();
        failToListTheRunningSteps(error);

        assertSame(error, assertThrows(InterruptedException.class, this::addWarning));
        assertEquals(List.of(), logs.getMessages());
    }

    private void addWarning() throws InterruptedException {
        PipelineUtil.addWarning(run, listener, Result.UNSTABLE, "message");
    }

    private void assertNoWarningAndNoError() throws Exception {
        addWarning();

        verify(node, never()).addOrReplaceAction(any());
        assertEquals(List.of(), logs.getMessages());
    }

    @SuppressWarnings("unchecked")
    private void failToListTheRunningSteps(Exception error) throws Exception {
        final ListenableFuture<List<StepExecution>> steps = mock(ListenableFuture.class);
        when(steps.get(anyLong(), any())).thenThrow(error);
        when(execution.getCurrentExecutions(true)).thenReturn(steps);
    }

    private Throwable getLoggedError() {
        assertEquals(1, logs.getRecords().size());
        return logs.getRecords().get(0).getThrown();
    }
}
