/*******************************************************************************
 * Copyright (c) 2025 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *******************************************************************************/
package org.eclipse.agents.services.protocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.agents.Activator;
import org.eclipse.agents.Tracer;
import org.eclipse.agents.chat.controller.AgentController;
import org.eclipse.agents.chat.controller.workspace.WorkspaceController;
import org.eclipse.agents.services.agent.IAgentService;
import org.eclipse.agents.services.protocol.AcpSchema.CreateTerminalRequest;
import org.eclipse.agents.services.protocol.AcpSchema.CreateTerminalResponse;
import org.eclipse.agents.services.protocol.AcpSchema.KillTerminalCommandRequest;
import org.eclipse.agents.services.protocol.AcpSchema.KillTerminalCommandResponse;
import org.eclipse.agents.services.protocol.AcpSchema.ReadTextFileRequest;
import org.eclipse.agents.services.protocol.AcpSchema.ReadTextFileResponse;
import org.eclipse.agents.services.protocol.AcpSchema.ReleaseTerminalResponse;
import org.eclipse.agents.services.protocol.AcpSchema.RequestPermissionRequest;
import org.eclipse.agents.services.protocol.AcpSchema.RequestPermissionResponse;
import org.eclipse.agents.services.protocol.AcpSchema.SessionNotification;
import org.eclipse.agents.services.protocol.AcpSchema.TerminalOutputRequest;
import org.eclipse.agents.services.protocol.AcpSchema.TerminalOutputResponse;
import org.eclipse.agents.services.protocol.AcpSchema.WaitForTerminalExitRequest;
import org.eclipse.agents.services.protocol.AcpSchema.WaitForTerminalExitResponse;
import org.eclipse.agents.services.protocol.AcpSchema.WriteTextFileRequest;
import org.eclipse.agents.services.protocol.AcpSchema.WriteTextFileResponse;
import org.eclipse.core.runtime.Path;
import org.eclipse.ui.texteditor.ITextEditor;

public class AcpClient implements IAcpClient {

	IAgentService service;
	private Map<String, TerminalSession> terminals = new ConcurrentHashMap<>();

	private static class TerminalSession {
		Process process;
		StringBuilder output = new StringBuilder();
		int outputByteLimit;
		boolean truncated = false;
		CompletableFuture<Integer> exitFuture = new CompletableFuture<>();

		TerminalSession(Process process, int outputByteLimit) {
			this.process = process;
			this.outputByteLimit = outputByteLimit;
		}
	}

	public AcpClient(IAgentService service) {
		this.service = service;
	}

	@Override
	public CompletableFuture<RequestPermissionResponse> requestPermission(RequestPermissionRequest request) {
		CompletableFuture<RequestPermissionResponse> future = new CompletableFuture<RequestPermissionResponse>();
		
		Activator.getDisplay().syncExec(new Runnable() {
			public void run() {
				AgentController.instance().acceptRequestsPermission(request, future);
			}
		});
		
		return future;
	}

	@Override
	public CompletableFuture<ReadTextFileResponse> readTextFile(ReadTextFileRequest request) {
		AgentController.instance().agentRequests(request);
		
		Path  absolutePath = new Path(request.path());
		CompletableFuture<ReadTextFileResponse> result = new CompletableFuture<ReadTextFileResponse>();
		WorkspaceController workspaceController = AgentController.getSession(request.sessionId()).getWorkspaceController();
		ITextEditor editor = WorkspaceController.findFileEditor(absolutePath);
		
		if (editor != null) {
			Activator.getDisplay().asyncExec(new Runnable() {
				public void run() {
					result.complete(new ReadTextFileResponse(null, 
							workspaceController.readFromEditor(editor, request.line(), request.limit())));
					
				}			
			});
		} else {
			new Thread() {
				@Override
				public void run() {
					result.complete(new ReadTextFileResponse(null, 
							workspaceController.readFromFile(absolutePath, request.line(), request.limit())));
				}
				
			}.start();
			
		}
		
		return result;
	}

	@Override
	public CompletableFuture<WriteTextFileResponse> writeTextFile(WriteTextFileRequest request) {
		AgentController.instance().agentRequests(request);
		
		Path absolutePath = new Path(request.path());
		CompletableFuture<WriteTextFileResponse> result = new CompletableFuture<WriteTextFileResponse>();
		WorkspaceController workspaceController = AgentController.getSession(request.sessionId()).getWorkspaceController();

		new Thread() {
			@Override
			public void run() {
				Activator.getDisplay().syncExec(new Runnable() {
					public void run() {
						ITextEditor editor = WorkspaceController.findFileEditor(absolutePath);
						if (editor != null) {
							workspaceController.writeToEditor(absolutePath, editor, request.content());
							result.complete(new WriteTextFileResponse(null));
						}
					}			
				});
				if (!result.isDone()) {
					workspaceController.writeToFile(absolutePath, request.content());
					result.complete(new WriteTextFileResponse(null));
				}
			}
			
		}.start();

		return result;
	}

	@Override
	public CompletableFuture<CreateTerminalResponse> terminalCreate(CreateTerminalRequest request) {
		AgentController.instance().agentRequests(request);

		CompletableFuture<CreateTerminalResponse> result = new CompletableFuture<>();
		String terminalId = UUID.randomUUID().toString();

		new Thread("Terminal-" + terminalId) {
			@Override
			public void run() {
				try {
					List<String> cmd = new ArrayList<>();
					cmd.add(request.command());
					if (request.args() != null) {
						for (String arg : request.args()) {
							cmd.add(arg);
						}
					}

					ProcessBuilder pb = new ProcessBuilder(cmd);
					if (request.cwd() != null) {
						pb.directory(new java.io.File(request.cwd()));
					}
					if (request.env() != null) {
						pb.environment().put(request.env().name(), request.env().value());
					}
					pb.redirectErrorStream(true);

					Process process = pb.start();
					int limit = request.outputByteLimit() != null ? request.outputByteLimit() : 1024 * 1024;
					TerminalSession session = new TerminalSession(process, limit);
					terminals.put(terminalId, session);

					result.complete(new CreateTerminalResponse(null, terminalId));

					// Read output in background
					BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
					String line;
					while ((line = reader.readLine()) != null) {
						synchronized (session.output) {
							if (session.output.length() < session.outputByteLimit) {
								session.output.append(line).append("\n");
							} else {
								session.truncated = true;
							}
						}
					}

					int exitCode = process.waitFor();
					session.exitFuture.complete(exitCode);

				} catch (IOException | InterruptedException e) {
					Tracer.trace().trace(Tracer.ACP, "Terminal error", e);
					if (!result.isDone()) {
						result.completeExceptionally(e);
					}
				}
			}
		}.start();

		return result;
	}

	@Override
	public CompletableFuture<TerminalOutputResponse> terminalOutput(TerminalOutputRequest request) {
		AgentController.instance().agentRequests(request);

		CompletableFuture<TerminalOutputResponse> result = new CompletableFuture<>();
		TerminalSession session = terminals.get(request.terminalId());

		if (session == null) {
			result.complete(new TerminalOutputResponse(null, null, "", false));
			return result;
		}

		new Thread("TerminalOutput-" + request.terminalId()) {
			@Override
			public void run() {
				// Wait briefly for output to accumulate
				try { Thread.sleep(100); } catch (InterruptedException e) { }

				String output;
				boolean truncated;
				Integer exitCode = null;
				String signal = null;

				synchronized (session.output) {
					output = session.output.toString();
					session.output.setLength(0);
					truncated = session.truncated;
					session.truncated = false;
				}

				if (session.exitFuture.isDone()) {
					try {
						exitCode = session.exitFuture.get();
					} catch (Exception e) { }
				}

				AcpSchema.TerminalExitStatus exitStatus = null;
				if (exitCode != null) {
					exitStatus = new AcpSchema.TerminalExitStatus(null, exitCode, signal);
				}

				result.complete(new TerminalOutputResponse(null, exitStatus, output, truncated));
			}
		}.start();

		return result;
	}

	@Override
	public CompletableFuture<ReleaseTerminalResponse> terminalRelease(WaitForTerminalExitRequest request) {
		AgentController.instance().agentRequests(request);

		TerminalSession session = terminals.remove(request.terminalId());
		if (session != null && session.process.isAlive()) {
			session.process.destroy();
		}
		return CompletableFuture.completedFuture(new ReleaseTerminalResponse(null));
	}

	@Override
	public CompletableFuture<WaitForTerminalExitResponse> terminalWaitForExit(CreateTerminalRequest request) {
		AgentController.instance().agentRequests(request);

		CompletableFuture<WaitForTerminalExitResponse> result = new CompletableFuture<>();
		TerminalSession session = terminals.get(request.sessionId());

		if (session == null) {
			result.complete(new WaitForTerminalExitResponse(null, null, null));
			return result;
		}

		session.exitFuture.thenAccept(exitCode -> {
			result.complete(new WaitForTerminalExitResponse(null, exitCode, null));
		});

		return result;
	}

	@Override
	public CompletableFuture<KillTerminalCommandResponse> terminalKill(KillTerminalCommandRequest request) {
		AgentController.instance().agentRequests(request);

		TerminalSession session = terminals.get(request.terminalId());
		if (session != null && session.process.isAlive()) {
			session.process.destroyForcibly();
			session.exitFuture.complete(-1);
		}
		return CompletableFuture.completedFuture(new KillTerminalCommandResponse(null));
	}

	@Override
	public void update(SessionNotification notification) {
		AgentController.instance().agentNotifies(notification);
	}

}
